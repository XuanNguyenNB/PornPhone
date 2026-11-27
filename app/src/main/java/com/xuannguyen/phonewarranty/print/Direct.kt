package com.xuannguyen.phonewarranty.print

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import androidx.core.content.edit

/** What the user asked to print; each printer path lays it out its own way. */
sealed interface PrintJob {
    val name: String
    class Image(override val name: String, val bitmap: Bitmap) : PrintJob
    class Labels(override val name: String, val labels: List<LabelData>) : PrintJob
}

/** Android print system pages (office Wi-Fi printers through Mopria or the maker's plugin). */
fun PrintJob.systemPages(context: Context): (Int, Int) -> List<PrintPage> = when (this) {
    is PrintJob.Image -> { w, h -> imagePages(bitmap, w, h) }
    is PrintJob.Labels -> { w, h -> labelPages(Fonts(context), labels, w, h) }
}

enum class Lang(val label: String, val hint: String) {
    ESCPOS("Máy in bill", "ESC/POS · giấy cuộn 58/80 mm"),
    TSPL("Máy in tem", "TSPL · Xprinter, HPRT, Gprinter, TSC, máy in đơn vận chuyển"),
    ZPL("Máy in tem ZPL", "Zebra và máy giả lập ZPL"),
}

/** Bluetooth names of shipping-label printers that speak TSPL only: HPRT/Hanin N41, N43…, Xprinter XP-3xx/4xx, TSC. */
val LABEL_PRINTER_NAME = Regex("^(N4\\d|Hanin|XP-[34]\\d\\d|TSC)|label", RegexOption.IGNORE_CASE)

/** Paper presets in mm (width to height). Bills are continuous, so only the width matters. */
val BILL_SIZES = listOf(58, 80)
val LABEL_SIZES = listOf(100 to 150, 75 to 100, 50 to 30, 40 to 30)

/** "A7 · 75×100": thermal rolls are sold by these names (not the ISO A sizes), so shops look for them. */
fun labelSizeName(widthMm: Int, heightMm: Int): String {
    val name = when (widthMm to heightMm) { 100 to 150 -> "A6"; 75 to 100 -> "A7"; else -> null }
    return listOfNotNull(name, "$widthMm×$heightMm").joinToString(" · ")
}

/** A thermal printer reached directly: Bluetooth MAC "AA:BB:…" or a LAN/Wi-Fi "192.168.1.50[:9100]". */
data class DirectPrinter(
    val address: String, val name: String,
    val lang: Lang = Lang.ESCPOS, val widthMm: Int = 58, val heightMm: Int = 0,
    /** 1..15 (TSPL DENSITY; ZPL darkness is twice this). Bill printers keep their own setting. */
    val density: Int = 8,
) {
    val isNetwork get() = !BT_MAC.matches(address)
    val isLabel get() = lang != Lang.ESCPOS

    /** Printable width in dots at 203 dpi (8 dots/mm); 58/80 mm bill rolls print 48/72 mm. */
    val dots get() = if (isLabel) widthMm * 8 else when (widthMm) { 58 -> 384; 80 -> 576; else -> (widthMm - 10) * 8 }
    val sizeLabel get() = if (isLabel) labelSizeName(widthMm, heightMm) + " mm" else "$widthMm mm"

    /** Null when the size can be printed; otherwise what to fix. */
    fun sizeError() = when {
        !isLabel && widthMm !in 48..112 -> "Khổ bill phải từ 48 đến 112 mm"
        isLabel && widthMm !in 20..110 -> "Chiều rộng tem phải từ 20 đến 110 mm"
        isLabel && heightMm !in 10..300 -> "Chiều cao tem phải từ 10 đến 300 mm"
        else -> null
    }
}

private val BT_MAC = Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")

/** Kept on this phone only: each phone pairs with its own printer. */
object PrinterPrefs {
    private fun prefs(context: Context) = context.getSharedPreferences("printer", Context.MODE_PRIVATE)

    fun load(context: Context): DirectPrinter? = prefs(context).run {
        val address = getString("address", null) ?: return null
        DirectPrinter(
            address, getString("name", null) ?: address,
            Lang.entries.firstOrNull { it.name == getString("lang", null) } ?: Lang.ESCPOS,
            getInt("width", 58), getInt("height", 0), getInt("density", 8),
        )
    }

    fun save(context: Context, p: DirectPrinter) = prefs(context).edit {
        putString("address", p.address); putString("name", p.name); putString("lang", p.lang.name)
        putInt("width", p.widthMm); putInt("height", p.heightMm); putInt("density", p.density)
    }

    fun forget(context: Context) = prefs(context).edit { clear() }
}

/** A sample label sized to the printer, for "In thử" and the preview. */
fun testJob(shopName: String, p: DirectPrinter) =
    PrintJob.Labels("in-thu", listOf(LabelData(shopName, "In thử · ${p.lang.label}", "TEST-0123456789", "Khổ ${p.sizeLabel}" + if (p.isLabel) " · đậm ${p.density}" else "")))

// ---------- Encoding ----------

/** 1 bit per dot, MSB = leftmost, rows padded to whole bytes; true bit = dark. Plain threshold keeps text crisp (dithering blurs it). */
class Mono(val widthBytes: Int, val height: Int, val bits: ByteArray)

fun mono(src: Bitmap, dots: Int): Mono {
    val h = (src.height.toLong() * dots / src.width).toInt().coerceAtLeast(1)
    val scaled = if (src.width == dots) src else Bitmap.createScaledBitmap(src, dots, h, true)
    val wb = (dots + 7) / 8
    val out = ByteArray(wb * h)
    val row = IntArray(dots)
    for (y in 0 until h) {
        scaled.getPixels(row, 0, dots, 0, y, dots, 1)
        for (x in 0 until dots) {
            val c = row[x]
            // Transparent counts as paper.
            val a = Color.alpha(c) / 255f
            val lum = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) * a + 255 * (1 - a)
            if (lum < 160) out[y * wb + x / 8] = (out[y * wb + x / 8].toInt() or (0x80 ushr (x % 8))).toByte()
        }
    }
    if (scaled !== src) scaled.recycle()
    return Mono(wb, h, out)
}

private const val BAND = 128

/** ESC/POS raster (GS v 0) in bands of [BAND] rows: cheap printers garble one huge image command. */
fun escPos(images: List<Mono>): List<ByteArray> {
    val chunks = mutableListOf(byteArrayOf(0x1B, 0x40)) // ESC @ reset
    for (m in images) {
        var top = 0
        while (top < m.height) {
            val rows = minOf(BAND, m.height - top)
            chunks += ByteArrayOutputStream().apply {
                write(byteArrayOf(0x1D, 0x76, 0x30, 0, (m.widthBytes and 0xFF).toByte(), (m.widthBytes shr 8).toByte(), (rows and 0xFF).toByte(), (rows shr 8).toByte()))
                write(m.bits, top * m.widthBytes, rows * m.widthBytes)
            }.toByteArray()
            top += rows
        }
        chunks += byteArrayOf(0x1B, 0x64, 2) // ESC d 2: gap between labels
    }
    // Feed past the tear bar, then partial cut; printers without a cutter ignore GS V.
    chunks += byteArrayOf(0x1B, 0x64, 4, 0x1D, 0x56, 0x42, 0)
    return chunks
}

/** TSPL for label printers (Xprinter, Gprinter, HPRT, TSC…). In TSPL a 0 bit prints, so the bits are inverted. */
fun tspl(labels: List<Mono>, widthMm: Int, heightMm: Int, density: Int): List<ByteArray> = labels.map { m ->
    ByteArrayOutputStream().apply {
        write("SIZE $widthMm mm,$heightMm mm\r\nGAP 2 mm,0 mm\r\nDENSITY $density\r\nDIRECTION 1\r\nCLS\r\nBITMAP 0,0,${m.widthBytes},${m.height},0,".toByteArray())
        write(ByteArray(m.bits.size) { (m.bits[it].toInt() xor 0xFF).toByte() })
        write("\r\nPRINT 1,1\r\n".toByteArray())
    }.toByteArray()
}

private const val HEX = "0123456789ABCDEF"

/** ZPL: one ^GFA graphic per label, 1 bit = black, data as hex. */
fun zpl(labels: List<Mono>, density: Int): List<ByteArray> = labels.map { m ->
    val n = m.bits.size
    val hex = StringBuilder(n * 2).apply { m.bits.forEach { append(HEX[(it.toInt() shr 4) and 0xF]).append(HEX[it.toInt() and 0xF]) } }
    "~SD${(density * 2).toString().padStart(2, '0')}^XA^PW${m.widthBytes * 8}^LL${m.height}^FO0,0^GFA,$n,$n,${m.widthBytes},$hex^FS^XZ".toByteArray()
}

private fun page(w: Int, h: Int, draw: PrintPage) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); draw() } }

/**
 * What goes to the printer, drawn at its own dot size so small text stays sharp. Label printers get one page per
 * label (a long invoice continues on the next label); bill printers get one strip per item. Made one at a time:
 * a batch of 100 A6 labels would not fit in memory at once.
 */
fun PrintJob.renders(context: Context, p: DirectPrinter): Sequence<Bitmap> {
    val fonts = Fonts(context)
    val w = p.dots
    if (!p.isLabel) return when (this) {
        is PrintJob.Image -> sequenceOf(bitmap)
        is PrintJob.Labels -> labels.asSequence().map { label -> page(w, w * 3 / 5) { drawLabel(fonts, label, RectF(0f, 0f, w.toFloat(), w * 3 / 5f)) } }
    }
    val h = p.heightMm * 8
    val pages = when (this) {
        is PrintJob.Image -> imagePages(bitmap, w, h)
        is PrintJob.Labels -> singleLabelPages(fonts, labels, w, h)
    }
    return pages.asSequence().map { page(w, h, it) }
}

fun PrintJob.encode(context: Context, p: DirectPrinter): List<ByteArray> {
    p.sizeError()?.let { throw IllegalArgumentException(it) }
    val owned = (this as? PrintJob.Image)?.bitmap
    val monos = renders(context, p).map { b -> mono(b, p.dots).also { if (b !== owned) b.recycle() } }.toList()
    return when (p.lang) {
        Lang.ESCPOS -> escPos(monos)
        Lang.TSPL -> tspl(monos, p.widthMm, p.heightMm, p.density)
        Lang.ZPL -> zpl(monos, p.density)
    }
}

// ---------- Transport ----------

private val SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

@SuppressLint("MissingPermission") // the dialog asks for BLUETOOTH_CONNECT before it lists or prints
private fun connectBluetooth(context: Context, address: String): BluetoothSocket {
    val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: throw IOException("Máy này không có Bluetooth")
    if (!adapter.isEnabled) throw IOException("Bluetooth đang tắt. Bật Bluetooth rồi in lại.")
    try { adapter.cancelDiscovery() } catch (_: SecurityException) { /* needs SCAN on 12+; only speeds up connecting */ }
    val device = adapter.getRemoteDevice(address)
    // Printers differ: some refuse secure RFCOMM, some only answer on channel 1 with no SDP record.
    val attempts = listOf<(BluetoothDevice) -> BluetoothSocket>(
        { it.createRfcommSocketToServiceRecord(SPP) },
        { it.createInsecureRfcommSocketToServiceRecord(SPP) },
        { it.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType).invoke(it, 1) as BluetoothSocket },
    )
    var last: Exception? = null
    for (open in attempts) {
        val socket = try { open(device) } catch (e: Exception) { last = e; continue }
        try { socket.connect(); return socket } catch (e: IOException) { last = e; runCatching { socket.close() } }
    }
    throw IOException("Không kết nối được máy in Bluetooth", last)
}

private fun OutputStream.send(chunks: List<ByteArray>, paced: Boolean) {
    for (c in chunks) {
        // 512-byte writes with a pause: small printers drop data from bursts bigger than their buffer.
        var i = 0
        while (i < c.size) {
            val n = minOf(512, c.size - i)
            write(c, i, n); flush()
            i += n
            if (paced) Thread.sleep(15)
        }
    }
}

/** Sends [job] straight to the printer. Throws IOException with a message the shop can act on. */
suspend fun printDirect(context: Context, printer: DirectPrinter, job: PrintJob) = withContext(Dispatchers.IO) {
    val chunks = withContext(Dispatchers.Default) { job.encode(context, printer) }
    val total = chunks.sumOf { it.size }
    if (printer.isNetwork) {
        val host = printer.address.substringBefore(':').trim()
        val port = printer.address.substringAfter(':', "9100").trim().toIntOrNull() ?: 9100
        Socket().use { s ->
            try { s.connect(InetSocketAddress(host, port), 5000) } catch (e: IOException) {
                throw IOException("Không kết nối được $host:$port. Máy in phải bật và cùng mạng Wi-Fi với điện thoại.", e)
            }
            s.getOutputStream().send(chunks, paced = false)
            s.shutdownOutput()
        }
    } else connectBluetooth(context, printer.address).use { s ->
        s.outputStream.send(chunks, paced = true)
        // Closing right away cuts off what is still in the radio buffer on many printers. Budget ~10 KB/s, what cheap
        // Bluetooth printers take: an A6 TSPL label is ~120 KB, and losing its tail loses the PRINT command, so nothing prints.
        Thread.sleep((800 + total / 10).toLong().coerceAtMost(12_000))
    }
}
