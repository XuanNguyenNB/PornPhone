package com.xuannguyen.phonewarranty.print

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.xuannguyen.phonewarranty.R
import com.xuannguyen.phonewarranty.data.Shop
import com.xuannguyen.phonewarranty.logic.bankName
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.phoneDisplay
import com.xuannguyen.phonewarranty.logic.transferNote
import com.xuannguyen.phonewarranty.logic.vietQr
import java.io.File
import kotlin.math.min

/** Everything a warranty slip shows. Dates are already formatted. */
data class SlipData(
    val shop: Shop,
    val logo: Bitmap?,
    val customerName: String,
    val customerPhone: String,
    val deviceName: String,
    val serial: String,
    val imei2: String,
    val soldOn: String,
    val warrantyDays: Int,
    val expiresOn: String,
    val terms: String,
    val printedOn: String,
    val coverage: String = "",
)

/** A small sticker for the phone or its box. [line3] is "BH đến 25/10/2026" or "Bảo hành 180 ngày". */
data class LabelData(val shopName: String, val deviceName: String, val serial: String, val line3: String)

private const val ORANGE = 0xFFFF9900.toInt()
private const val INK = 0xFF1F1A16.toInt()
private const val GRAY = 0xFF6E625A.toInt()

class Fonts(context: Context) {
    val regular: Typeface = ResourcesCompat.getFont(context, R.font.bevietnampro_regular) ?: Typeface.DEFAULT
    val semibold: Typeface = ResourcesCompat.getFont(context, R.font.bevietnampro_semibold) ?: Typeface.DEFAULT_BOLD
    val bold: Typeface = ResourcesCompat.getFont(context, R.font.bevietnampro_extrabold) ?: Typeface.DEFAULT_BOLD
}

private fun paint(face: Typeface, size: Float, color: Int = INK) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size; this.color = color }

private fun layout(text: String, paint: TextPaint, width: Int, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL, spacing: Float = 1.15f) =
    StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setAlignment(align).setLineSpacing(0f, spacing).build()

private fun Canvas.drawLayout(layout: StaticLayout, x: Float, y: Float): Float {
    save(); translate(x, y); layout.draw(this); restore()
    return y + layout.height
}

/** QR holding just the serial: the shop's own scanner reads it and opens the device. */
fun qr(text: String): BitMatrix = QRCodeWriter().encode(
    text, BarcodeFormat.QR_CODE, 0, 0,
    mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.CHARACTER_SET to "UTF-8"),
)

/** Draws modules as rectangles, so the QR stays sharp in PDFs at any print size. */
fun Canvas.drawQr(matrix: BitMatrix, rect: RectF) {
    val cell = min(rect.width(), rect.height()) / matrix.width
    val p = Paint().apply { color = Color.BLACK; isAntiAlias = false }
    for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
        if (matrix[x, y]) drawRect(rect.left + x * cell, rect.top + y * cell, rect.left + (x + 1) * cell + 0.5f, rect.top + (y + 1) * cell + 0.5f, p)
    }
}

const val SLIP_WIDTH = 1080

/** VietQR on the left, the account and amount on the right so the customer can check before paying. Returns the bottom. */
private fun Canvas.drawPayQr(f: Fonts, shop: Shop, label: String, amount: Long, note: String, x: Float, y: Float, w: Float, qrSize: Float = 300f): Float {
    drawQr(qr(vietQr(shop.bankBin, shop.bankAccount, amount, note)), RectF(x, y, x + qrSize, y + qrSize))
    val tx = x + qrSize + 40
    val tw = (w - qrSize - 40).toInt()
    var ty = drawLayout(layout(label, paint(f.regular, 30f, GRAY), tw), tx, y)
    ty = drawLayout(layout(money(amount), paint(f.bold, 48f, 0xFFB86A00.toInt()), tw), tx, ty + 4)
    val account = listOf(bankName(shop.bankBin), shop.bankAccount, shop.bankHolder, transferNote(note).takeIf(String::isNotEmpty)?.let { "Nội dung: $it" })
        .filter { !it.isNullOrBlank() }.joinToString("\n")
    ty = drawLayout(layout(account, paint(f.semibold, 32f), tw, spacing = 1.25f), tx, ty + 16)
    return maxOf(y + qrSize, ty)
}

/** A one-off transfer request (deposit, installment) in the slip's look: shown on screen, sent by Zalo or printed. */
fun renderPayQr(context: Context, shop: Shop, logo: Bitmap?, title: String, details: String, amount: Long, note: String, printedOn: String): Bitmap {
    val f = Fonts(context)
    val w = SLIP_WIDTH
    val pad = 64f
    val inner = (w - 2 * pad).toInt()
    val bmp = Bitmap.createBitmap(w, 3000, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.WHITE)
    var y = c.drawDocHeader(f, shop, logo, title, w, pad, pad)
    if (details.isNotBlank()) y = c.drawLayout(layout(details, paint(f.semibold, 34f), inner, spacing = 1.25f), pad, y) + 36
    y = c.drawPayQr(f, shop, "Quét bằng app ngân hàng", amount, note, pad, y, inner.toFloat(), qrSize = 420f) + 40
    c.drawLine(pad, y, w - pad, y, Paint().apply { color = 0xFFE5DCD5.toInt(); strokeWidth = 3f })
    y = c.drawLayout(layout("In ngày $printedOn", paint(f.regular, 26f, GRAY), inner, Layout.Alignment.ALIGN_CENTER), pad, y + 24) + pad
    return Bitmap.createBitmap(bmp, 0, 0, w, min(y.toInt(), bmp.height)).also { if (it !== bmp) bmp.recycle() }
}

/** Logo + shop identity, then the orange title band. Shared by slip and invoice so they look like one set. */
private fun Canvas.drawDocHeader(f: Fonts, shop: Shop, logo: Bitmap?, title: String, w: Int, pad: Float, top: Float): Float {
    var y = top
    val logoSize = 150f
    val textX = if (logo != null) pad + logoSize + 32 else pad
    logo?.let {
        val s = min(logoSize / it.width, logoSize / it.height)
        val lw = it.width * s; val lh = it.height * s
        drawBitmap(it, null, RectF(pad + (logoSize - lw) / 2, y + (logoSize - lh) / 2, pad + (logoSize + lw) / 2, y + (logoSize + lh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
    }
    val textW = (w - pad - textX).toInt()
    var ty = drawLayout(layout(shop.name.ifBlank { "Cửa hàng" }, paint(f.bold, 54f), textW), textX, y)
    val contact = listOf(shop.phone.takeIf(String::isNotBlank)?.let { "ĐT/Zalo: $it" }, shop.address.takeIf(String::isNotBlank)).filterNotNull().joinToString("\n")
    if (contact.isNotEmpty()) ty = drawLayout(layout(contact, paint(f.regular, 32f, GRAY), textW), textX, ty + 8)
    y = maxOf(ty, if (logo != null) y + logoSize else ty) + 40
    drawRoundRect(RectF(pad, y, w - pad, y + 116), 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ORANGE })
    drawText(title, w / 2f, y + 78, paint(f.bold, 56f).apply { textAlign = Paint.Align.CENTER })
    return y + 116 + 48
}

/** Portrait warranty slip as an image (for Zalo) — the PDF/print path draws this same bitmap. */
fun renderSlip(context: Context, d: SlipData): Bitmap {
    val f = Fonts(context)
    val w = SLIP_WIDTH
    val pad = 64f
    val inner = (w - 2 * pad).toInt()
    val bmp = Bitmap.createBitmap(w, 4200, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.WHITE)
    var y = pad

    y = c.drawDocHeader(f, d.shop, d.logo, "PHIẾU BẢO HÀNH", w, pad, y)

    // Details (left) + QR (right)
    val qrSize = 330f
    val colW = (inner - qrSize - 40).toInt()
    c.drawQr(qr(d.serial), RectF(w - pad - qrSize, y, w - pad, y + qrSize))
    val qrBottom = c.drawLayout(layout("Quét mã tại cửa hàng\nđể tra bảo hành", paint(f.regular, 24f, GRAY), qrSize.toInt(), Layout.Alignment.ALIGN_CENTER), w - pad - qrSize, y + qrSize + 12)
    val label = paint(f.regular, 30f, GRAY)
    val value = paint(f.semibold, 40f)
    fun row(l: String, v: String, valuePaint: TextPaint = value) {
        y = c.drawLayout(layout(l, label, colW), pad, y)
        y = c.drawLayout(layout(v, valuePaint, colW), pad, y + 2) + 22
    }
    row("Khách hàng", d.customerName.ifBlank { "Khách lẻ" } + if (d.customerPhone.isNotBlank()) "\n${phoneDisplay(d.customerPhone)}" else "")
    row("Sản phẩm", d.deviceName)
    row("IMEI / Serial", d.serial + if (d.imei2.isNotBlank()) "\n${d.imei2}" else "")
    row("Ngày mua", d.soldOn)
    row("Thời hạn", "${d.warrantyDays} ngày")
    row("Bảo hành đến hết", d.expiresOn, paint(f.bold, 48f, 0xFFB86A00.toInt()))
    if (d.coverage.isNotBlank()) row("Gói bảo hành thêm", d.coverage)
    y = maxOf(y, qrBottom) + 12

    // Terms
    c.drawLine(pad, y, w - pad, y, Paint().apply { color = 0xFFE5DCD5.toInt(); strokeWidth = 3f })
    y += 36
    y = c.drawLayout(layout("ĐIỀU KIỆN BẢO HÀNH", paint(f.bold, 34f), inner), pad, y) + 12
    if (d.terms.isNotBlank()) y = c.drawLayout(layout(d.terms, paint(f.regular, 30f), inner, spacing = 1.3f), pad, y) + 40

    // Footer
    c.drawLine(pad, y, w - pad, y, Paint().apply { color = 0xFFE5DCD5.toInt(); strokeWidth = 3f })
    y += 32
    y = c.drawLayout(layout("Cảm ơn quý khách đã tin tưởng!", paint(f.semibold, 34f), inner, Layout.Alignment.ALIGN_CENTER), pad, y)
    y = c.drawLayout(layout("In ngày ${d.printedOn}", paint(f.regular, 26f, GRAY), inner, Layout.Alignment.ALIGN_CENTER), pad, y + 6) + pad

    return Bitmap.createBitmap(bmp, 0, 0, w, min(y.toInt(), bmp.height)).also { if (it !== bmp) bmp.recycle() }
}

/** Shrinks the text size (down to 60%) until [text] fits [maxWidth]: the serial must never be cut off. */
private fun fitted(text: String, face: Typeface, size: Float, maxWidth: Float, color: Int): TextPaint {
    val p = paint(face, size, color)
    while (p.measureText(text) > maxWidth && p.textSize > size * 0.6f) p.textSize *= 0.95f
    return p
}

/** Label is 5:3 (e.g. 50×30 mm). Sizes derive from [rect] so it works on a phone image and a PDF page alike. */
fun Canvas.drawLabel(fonts: Fonts, d: LabelData, rect: RectF) {
    val h = rect.height()
    val m = h * 0.07f
    val corner = h * 0.08f
    drawRoundRect(rect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
    drawRoundRect(rect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFD9CFC8.toInt(); strokeWidth = h * 0.008f })
    val qrSide = h * 0.62f
    val qrTop = rect.top + (h - qrSide) / 2
    drawQr(qr(d.serial), RectF(rect.left + m, qrTop, rect.left + m + qrSide, qrTop + qrSide))
    val x = rect.left + 2 * m + qrSide
    val tw = rect.right - m - x
    var y = rect.top + m
    fun line(text: String, p: TextPaint) {
        y += -p.fontMetrics.ascent
        drawText(TextUtils.ellipsize(text, p, tw, TextUtils.TruncateAt.END).toString(), x, y, p)
        y += p.fontMetrics.descent + h * 0.025f
    }
    if (d.shopName.isNotBlank()) line(d.shopName.uppercase(), paint(fonts.semibold, h * 0.07f, GRAY))
    // Model names are long ("Samsung Galaxy S26 Ultra 12/256GB"): allow two lines.
    val name = StaticLayout.Builder.obtain(d.deviceName, 0, d.deviceName.length, paint(fonts.bold, h * 0.095f), tw.toInt())
        .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setLineSpacing(0f, 1.0f).build()
    y = drawLayout(name, x, y) + h * 0.025f
    line(d.serial, fitted(d.serial, fonts.semibold, h * 0.09f, tw, INK))
    line(d.line3, fitted(d.line3, fonts.semibold, h * 0.085f, tw, 0xFFB86A00.toInt()))
}

fun renderLabel(context: Context, d: LabelData): Bitmap {
    val bmp = Bitmap.createBitmap(900, 540, Bitmap.Config.ARGB_8888)
    Canvas(bmp).apply { drawColor(Color.WHITE); drawLabel(Fonts(context), d, RectF(0f, 0f, 900f, 540f)) }
    return bmp
}

// ---------- PDF ----------

const val A4_W = 595
const val A4_H = 842

private const val SHEET_MARGIN = 20f
private const val SHEET_GAP = 6f
private const val SHEET_COLS = 3
private const val LABEL_W = (A4_W - 2 * SHEET_MARGIN - (SHEET_COLS - 1) * SHEET_GAP) / SHEET_COLS
private const val LABEL_H = LABEL_W * 0.6f
private val SHEET_ROWS = ((A4_H - 2 * SHEET_MARGIN + SHEET_GAP) / (LABEL_H + SHEET_GAP)).toInt()
val LABELS_PER_PAGE = SHEET_COLS * SHEET_ROWS

/** One A4 page of labels in PDF points: 3 columns, as many rows as fit. */
fun Canvas.drawLabelSheet(fonts: Fonts, labels: List<LabelData>) = labels.take(LABELS_PER_PAGE).forEachIndexed { i, label ->
    val left = SHEET_MARGIN + (i % SHEET_COLS) * (LABEL_W + SHEET_GAP)
    val top = SHEET_MARGIN + (i / SHEET_COLS) * (LABEL_H + SHEET_GAP)
    drawLabel(fonts, label, RectF(left, top, left + LABEL_W, top + LABEL_H))
}

/** Labels tiled on A4, ready to print on sticker sheets or cut by hand. */
fun labelsPdf(context: Context, labels: List<LabelData>, out: File) {
    val fonts = Fonts(context)
    val doc = PdfDocument()
    labels.chunked(LABELS_PER_PAGE).forEachIndexed { pageIndex, pageLabels ->
        val page = doc.startPage(PdfDocument.PageInfo.Builder(A4_W, A4_H, pageIndex + 1).create())
        page.canvas.drawLabelSheet(fonts, pageLabels)
        doc.finishPage(page)
    }
    out.outputStream().use { doc.writeTo(it) }
    doc.close()
}

// ---------- Print pages (laid out for the paper picked in the print dialog) ----------

/** Draws one printed page; its size comes from the print dialog. */
typealias PrintPage = Canvas.() -> Unit

private const val PRINT_MARGIN = 14f

/** Lowest all-white row in the last fifth of [from]..[to], so a page break never slices a line of text; else [to]. */
private fun Bitmap.cutRow(from: Int, to: Int): Int {
    val row = IntArray(width)
    for (y in to - 1 downTo from + (to - from) * 4 / 5) {
        getPixels(row, 0, width, 0, y, width, 1)
        if (row.all { it == Color.WHITE }) return y + 1
    }
    return to
}

/**
 * A slip or invoice on [pageW]×[pageH] points. It stays on one page while that keeps at least 60% of the paper width
 * (a slip on A5/A4); longer ones (big invoices, thermal rolls) print full width and continue on the next page.
 */
fun imagePages(img: Bitmap, pageW: Int, pageH: Int): List<PrintPage> {
    val w = pageW - 2 * PRINT_MARGIN
    val h = pageH - 2 * PRINT_MARGIN
    val full = w / img.width
    val fit = min(full, h / img.height)
    val filter = Paint(Paint.FILTER_BITMAP_FLAG)
    if (fit >= full * 0.6f) return listOf {
        val left = (pageW - img.width * fit) / 2
        drawBitmap(img, null, RectF(left, PRINT_MARGIN, left + img.width * fit, PRINT_MARGIN + img.height * fit), filter)
    }
    val slice = (h / full).toInt().coerceAtLeast(50)
    val pages = mutableListOf<PrintPage>()
    var top = 0
    while (top < img.height) {
        val t = top
        val bottom = if (t + slice >= img.height) img.height else img.cutRow(t, t + slice)
        pages += { drawBitmap(img, Rect(0, t, img.width, bottom), RectF(PRINT_MARGIN, PRINT_MARGIN, PRINT_MARGIN + w, PRINT_MARGIN + (bottom - t) * full), filter) }
        top = bottom
    }
    return pages
}

/** Office paper (wider than ~105 mm) gets the A4 sticker sheet scaled to fit; label printers get one label per page. */
fun labelPages(fonts: Fonts, labels: List<LabelData>, pageW: Int, pageH: Int): List<PrintPage> {
    if (pageW > 300) {
        val s = min(pageW.toFloat() / A4_W, pageH.toFloat() / A4_H)
        return labels.chunked(LABELS_PER_PAGE).map { chunk -> { scale(s, s); drawLabelSheet(fonts, chunk) } }
    }
    return singleLabelPages(fonts, labels, pageW, pageH)
}

/** One label per page, as large as the page allows at 5:3. */
fun singleLabelPages(fonts: Fonts, labels: List<LabelData>, pageW: Int, pageH: Int): List<PrintPage> {
    val lw = min(pageW.toFloat(), pageH / 0.6f)
    val lh = lw * 0.6f
    val left = (pageW - lw) / 2
    val top = (pageH - lh) / 2
    return labels.map { label -> { drawLabel(fonts, label, RectF(left, top, left + lw, top + lh)) } }
}


// ---------- Invoice ----------

data class InvoiceLine(val text: String, val sub: String, val qty: Int, val amount: Long, val deduction: Boolean = false)

data class InvoiceData(
    val shop: Shop, val logo: Bitmap?, val code: String, val date: String,
    val customer: String, val phone: String, val lines: List<InvoiceLine>,
    val discount: Long, val deposit: Long, val due: Long, val paid: Long,
    val installments: List<Pair<String, Long>>, val printedOn: String,
    /** What the VietQR asks for ("Còn lại", "Kỳ 1"); no QR when 0 or the shop has no bank account. */
    val payLabel: String = "", val payAmount: Long = 0,
)

/** Sales invoice in the same look as the warranty slip; items, totals, what's still owed and the installment plan. */
fun renderInvoice(context: Context, d: InvoiceData): Bitmap {
    val f = Fonts(context)
    val w = SLIP_WIDTH
    val pad = 64f
    val inner = (w - 2 * pad).toInt()
    val bmp = Bitmap.createBitmap(w, 6000, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(Color.WHITE)
    var y = c.drawDocHeader(f, d.shop, d.logo, "HÓA ĐƠN BÁN HÀNG", w, pad, pad)
    y = c.drawLayout(layout("Số ${d.code} · ${d.date}", paint(f.semibold, 32f, GRAY), inner), pad, y)
    if (d.customer.isNotBlank()) y = c.drawLayout(layout("Khách hàng: ${d.customer}" + if (d.phone.isNotBlank()) " · ${phoneDisplay(d.phone)}" else "", paint(f.semibold, 34f), inner), pad, y + 8)
    y += 28
    val line = Paint().apply { color = 0xFFE5DCD5.toInt(); strokeWidth = 3f }
    c.drawLine(pad, y, w - pad, y, line); y += 24
    val amountW = 300
    val textW = inner - amountW - 24
    for (l in d.lines) {
        val top = y
        y = c.drawLayout(layout((if (l.qty > 1) "${l.qty} × " else "") + l.text, paint(f.semibold, 34f), textW), pad, y)
        if (l.sub.isNotBlank()) y = c.drawLayout(layout(l.sub, paint(f.regular, 26f, GRAY), textW), pad, y + 2)
        c.drawLayout(layout((if (l.deduction) "−" else "") + money(l.amount), paint(f.semibold, 34f, if (l.deduction) 0xFF3F6A3A.toInt() else INK), amountW, Layout.Alignment.ALIGN_OPPOSITE), w - pad - amountW, top)
        y += 20
    }
    c.drawLine(pad, y, w - pad, y, line); y += 24
    fun total(label: String, amount: String, bold: Boolean = false) {
        val p = paint(if (bold) f.bold else f.regular, if (bold) 44f else 32f)
        c.drawLayout(layout(amount, p, inner, Layout.Alignment.ALIGN_OPPOSITE), pad, y)
        y = c.drawLayout(layout(label, paint(if (bold) f.bold else f.regular, if (bold) 40f else 32f, if (bold) INK else GRAY), inner), pad, y) + 14
    }
    if (d.discount > 0) total("Giảm giá", "−" + money(d.discount))
    if (d.deposit > 0) total("Đã đặt cọc", "−" + money(d.deposit))
    total(if (d.due < 0) "Shop trả lại khách" else "Tổng thanh toán", money(kotlin.math.abs(d.due)), bold = true)
    if (d.due > 0) {
        total("Khách đã trả", money(d.paid))
        if (d.paid < d.due) total("Còn lại", money(d.due - d.paid), bold = true)
    }
    if (d.installments.isNotEmpty()) {
        y += 12
        y = c.drawLayout(layout("LỊCH TRẢ GÓP", paint(f.bold, 34f), inner), pad, y) + 8
        d.installments.forEach { (label, amount) -> total(label, money(amount)) }
    }
    if (d.payAmount > 0 && d.shop.hasBank) {
        c.drawLine(pad, y + 12, w - pad, y + 12, line)
        y = c.drawPayQr(f, d.shop, "Quét mã để chuyển khoản · ${d.payLabel}", d.payAmount, d.code, pad, y + 44, inner.toFloat()) + 20
    }
    c.drawLine(pad, y + 12, w - pad, y + 12, line); y += 44
    y = c.drawLayout(layout("Cảm ơn quý khách! Phiếu bảo hành từng máy được gửi kèm.", paint(f.semibold, 30f), inner, Layout.Alignment.ALIGN_CENTER), pad, y)
    y = c.drawLayout(layout("In ngày ${d.printedOn}", paint(f.regular, 26f, GRAY), inner, Layout.Alignment.ALIGN_CENTER), pad, y + 6) + pad
    return Bitmap.createBitmap(bmp, 0, 0, w, min(y.toInt(), bmp.height)).also { if (it !== bmp) bmp.recycle() }
}
