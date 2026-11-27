package com.xuannguyen.phonewarranty.print

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

const val ZALO_PACKAGE = "com.zing.zalo"

/** Files under cache/share are exposed through the FileProvider declared in the manifest. */
fun shareDir(context: Context) = File(context.cacheDir, "share").apply { mkdirs() }

fun Bitmap.savePng(file: File): File = file.also { f -> f.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) } }

/** Opens Zalo's share sheet directly when [toZalo] and Zalo is installed, otherwise the system chooser. */
fun shareFile(context: Context, file: File, mime: String, text: String, toZalo: Boolean = false) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, text)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    if (toZalo) try {
        context.startActivity(Intent(send).setPackage(ZALO_PACKAGE))
        return
    } catch (_: ActivityNotFoundException) { /* no Zalo: fall through to the chooser */ }
    context.startActivity(Intent.createChooser(send, "Gửi qua"))
}

/** Saves to Pictures/PhieuBaoHanh so the shop can find it in the gallery; no storage permission needed on API 29+. */
fun saveToGallery(context: Context, bitmap: Bitmap, name: String): Boolean {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PhieuBaoHanh")
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: false
}

/**
 * Sends pages to the Android print system (Wi-Fi printers, Mopria, thermal printer plugins). [pages] is laid out again
 * for whatever paper the user picks in the dialog, so nothing prints shrunk in a corner or squeezed onto one page.
 */
fun printPages(context: Context, jobName: String, media: PrintAttributes.MediaSize, pages: (pageW: Int, pageH: Int) -> List<PrintPage>) {
    val adapter = object : PrintDocumentAdapter() {
        var pageW = 0
        var pageH = 0
        var laid = emptyList<PrintPage>()

        override fun onLayout(old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal, callback: LayoutResultCallback, extras: Bundle?) {
            if (cancel.isCanceled) return callback.onLayoutCancelled()
            val size = new.mediaSize ?: return callback.onLayoutFailed("Chưa chọn khổ giấy")
            pageW = (size.widthMils * 72 / 1000f).roundToInt()
            pageH = (size.heightMils * 72 / 1000f).roundToInt()
            laid = try { pages(pageW, pageH) } catch (e: Exception) { return callback.onLayoutFailed(e.message) }
            val info = PrintDocumentInfo.Builder("$jobName.pdf").setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(laid.size).build()
            callback.onLayoutFinished(info, new != old)
        }

        override fun onWrite(ranges: Array<out PageRange>, destination: ParcelFileDescriptor, cancel: CancellationSignal, callback: WriteResultCallback) {
            val doc = PdfDocument()
            try {
                laid.forEachIndexed { i, draw ->
                    if (cancel.isCanceled) return callback.onWriteCancelled()
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create())
                    page.canvas.draw()
                    doc.finishPage(page)
                }
                // The framework owns and closes the descriptor.
                doc.writeTo(FileOutputStream(destination.fileDescriptor))
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message)
            } finally {
                doc.close()
            }
        }
    }
    (context.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(jobName, adapter, PrintAttributes.Builder().setMediaSize(media).build())
}
