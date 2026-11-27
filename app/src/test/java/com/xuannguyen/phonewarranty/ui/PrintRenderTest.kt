package com.xuannguyen.phonewarranty.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.robolectric.RuntimeEnvironment
import com.xuannguyen.phonewarranty.data.DEFAULT_TERMS
import com.xuannguyen.phonewarranty.data.Shop
import com.xuannguyen.phonewarranty.print.A4_H
import com.xuannguyen.phonewarranty.print.A4_W
import com.xuannguyen.phonewarranty.print.Fonts
import com.xuannguyen.phonewarranty.print.LABELS_PER_PAGE
import com.xuannguyen.phonewarranty.print.LabelData
import com.xuannguyen.phonewarranty.print.SlipData
import com.xuannguyen.phonewarranty.print.drawLabelSheet
import com.xuannguyen.phonewarranty.print.escPos
import com.xuannguyen.phonewarranty.print.imagePages
import com.xuannguyen.phonewarranty.print.mono
import com.xuannguyen.phonewarranty.print.tspl
import com.xuannguyen.phonewarranty.print.zpl
import com.xuannguyen.phonewarranty.print.DirectPrinter
import com.xuannguyen.phonewarranty.print.Lang
import com.xuannguyen.phonewarranty.print.PrintJob
import com.xuannguyen.phonewarranty.print.encode
import com.xuannguyen.phonewarranty.print.labelPages
import com.xuannguyen.phonewarranty.print.renderLabel
import com.xuannguyen.phonewarranty.print.renderSlip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the printable slip, a label and a label sheet to app/screenshots for visual review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PrintRenderTest {
    private val context = RuntimeEnvironment.getApplication()
    private val shop = Shop("Phúc Mobile", "0912 345 678", "123 Nguyễn Huệ, Q.1, TP.HCM", DEFAULT_TERMS)
    private fun save(b: Bitmap, name: String) {
        File("screenshots").apply { mkdirs() }.resolve(name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun fakeLogo() = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also {
        Canvas(it).apply { drawColor(Color.BLACK); drawCircle(150f, 150f, 110f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF9900.toInt() }) }
    }

    @Test fun slip() {
        val slip = renderSlip(context, SlipData(shop, fakeLogo(), "Nguyễn Văn Phúc", "0912345678", "Oppo Find X9 Ultra 16/512GB", "866024089231891", "866024089231909",
            "21/10/2026", 180, "19/04/2027", DEFAULT_TERMS, "21/10/2026"))
        assertEquals(1080, slip.width)
        assertTrue("slip is cropped to content", slip.height in 1200..3000)
        save(slip, "09_slip.png")
    }

    @Test fun slipWithoutLogoOrCustomer() = save(renderSlip(context, SlipData(Shop(), null, "", "", "Redmi K90", "70139/R5XN12206", "", "21/10/2026", 90, "19/01/2027", "", "21/10/2026")), "09_slip_minimal.png")

    @Test fun label() = save(renderLabel(context, LabelData("Phúc Mobile", "Samsung Galaxy S26 Ultra 12/256GB", "352906111234565", "BH đến 19/04/2027")), "10_label.png")

    @Test fun invoice() {
        val inv = com.xuannguyen.phonewarranty.print.renderInvoice(context, com.xuannguyen.phonewarranty.print.InvoiceData(
            shop.copy(bankBin = "970436", bankAccount = "0123456789", bankHolder = "NGUYEN VAN PHUC"), fakeLogo(), "DH261021001", "21/10/2026", "Nguyễn Văn Phúc", "0912345678",
            listOf(
                com.xuannguyen.phonewarranty.print.InvoiceLine("Oppo Find X9 Ultra 16/512", "", 1, 26_900_000),
                com.xuannguyen.phonewarranty.print.InvoiceLine("Cường lực Oppo X9", "Phụ kiện", 2, 300_000),
                com.xuannguyen.phonewarranty.print.InvoiceLine("Gia hạn bảo hành +12 tháng", "Bảo hành mở rộng", 1, 500_000),
                com.xuannguyen.phonewarranty.print.InvoiceLine("Thu máy cũ: iPhone 13", "", 1, 6_500_000, deduction = true),
            ),
            200_000, 0, 21_000_000, 5_000_000,
            listOf("Kỳ 1/6 · 21/11/2026" to 2_667_000L, "Kỳ 2/6 · 21/12/2026" to 2_667_000L), "21/10/2026",
            payLabel = "Kỳ 1/6", payAmount = 2_667_000,
        ))
        save(inv, "27_invoice.png")
    }

    @Test fun payQr() {
        val img = com.xuannguyen.phonewarranty.print.renderPayQr(context, shop.copy(bankBin = "970422", bankAccount = "0912345678", bankHolder = "NGUYEN VAN PHUC"), fakeLogo(),
            "PHIẾU ĐẶT CỌC", "Trần Mai\nCọc giữ máy Oppo Find X9 Ultra 16/512GB\nGiữ đến 24/10/2026", 2_000_000, "Coc Tran Mai", "21/10/2026")
        assertTrue("cropped to content", img.height in 900..2000)
        // What a bank app reads off the printed image must be the exact VietQR payload.
        val px = IntArray(img.width * img.height).also { img.getPixels(it, 0, img.width, 0, 0, img.width, img.height) }
        val read = com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(img.width, img.height, px)))).text
        assertEquals(com.xuannguyen.phonewarranty.logic.vietQr("970422", "0912345678", 2_000_000, "Coc Tran Mai"), read)
        save(img, "28_pay_qr.png")
    }

    @Test fun sheet() {
        assertEquals(21, LABELS_PER_PAGE)
        val scale = 2f
        val bmp = Bitmap.createBitmap((A4_W * scale).toInt(), (A4_H * scale).toInt(), Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            drawColor(Color.WHITE); scale(scale, scale)
            drawLabelSheet(Fonts(context), List(23) { LabelData("Phúc Mobile", "Redmi K90", "70139/R5XN1220$it", "Bảo hành 180 ngày") })
        }
        save(bmp, "11_label_sheet.png")
    }

    @Test fun pagesFollowThePaper() {
        val slip = Bitmap.createBitmap(1080, 2500, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertEquals("slip stays on one A5 page", 1, imagePages(slip, 420, 595).size)
        val invoice = Bitmap.createBitmap(1080, 6000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertEquals("long invoice continues full width on A5", 4, imagePages(invoice, 420, 595).size)
        val labels = List(23) { LabelData("Shop", "Redmi K90", "SN$it", "BH 180 ngày") }
        assertEquals("A4 sheets", 2, labelPages(Fonts(context), labels, A4_W, A4_H).size)
        assertEquals("label printer: one per sticker", 23, labelPages(Fonts(context), labels, 142, 85).size)
    }

    @Test fun thermalEncoding() {
        // 16×300 image: left 8 dots black, right 8 white.
        val img = Bitmap.createBitmap(16, 300, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE); Canvas(this).drawRect(0f, 0f, 8f, 300f, Paint().apply { color = Color.BLACK })
        }
        val m = mono(img, 16)
        assertEquals(2, m.widthBytes); assertEquals(300, m.height)
        assertEquals(0xFF.toByte(), m.bits[0]); assertEquals(0.toByte(), m.bits[1])

        val chunks = escPos(listOf(m))
        val bands = chunks.filter { it.size > 8 && it[0] == 0x1D.toByte() && it[1] == 0x76.toByte() }
        assertEquals("300 rows in 128-row bands", 3, bands.size)
        assertEquals(listOf(128, 128, 44), bands.map { (it[6].toInt() and 0xFF) or ((it[7].toInt() and 0xFF) shl 8) })
        bands.forEach { assertEquals(8 + 2 * ((it[6].toInt() and 0xFF) or ((it[7].toInt() and 0xFF) shl 8)), it.size) }

        val label = tspl(listOf(m), 50, 30, 8).single()
        val head = "SIZE 50 mm,30 mm\r\nGAP 2 mm,0 mm\r\nDENSITY 8\r\nDIRECTION 1\r\nCLS\r\nBITMAP 0,0,2,300,0,".toByteArray()
        assertEquals(String(head), String(label, 0, head.size))
        assertEquals("TSPL prints 0 bits", 0.toByte(), label[head.size]); assertEquals(0xFF.toByte(), label[head.size + 1])
        assertTrue(String(label).endsWith("PRINT 1,1\r\n"))
    }

    @Test fun labelPrinterJobs() {
        val m = mono(Bitmap.createBitmap(16, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }, 16)
        assertEquals("~SD16^XA^PW16^LL2^FO0,0^GFA,4,4,2,FFFFFFFF^FS^XZ", String(zpl(listOf(m), 8).single()))

        val a6 = DirectPrinter("AA:BB:CC:DD:EE:FF", "N41BT", Lang.TSPL, 100, 150)
        val labels = PrintJob.Labels("t", List(3) { LabelData("Shop", "Redmi K90", "SN$it", "BH 180 ngày") })
        val out = labels.encode(context, a6)
        assertEquals("one TSPL label per sticker", 3, out.size)
        assertTrue(String(out[0], 0, 60).startsWith("SIZE 100 mm,150 mm"))
        assertTrue(String(out[0]).contains("BITMAP 0,0,100,1200,0,"))

        val invoice = Bitmap.createBitmap(1080, 6000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertTrue("long invoice spans several A6 labels", PrintJob.Image("i", invoice).encode(context, a6).size > 1)
        assertEquals("Chiều cao tem phải từ 10 đến 300 mm", a6.copy(heightMm = 0).sizeError())
    }
}
