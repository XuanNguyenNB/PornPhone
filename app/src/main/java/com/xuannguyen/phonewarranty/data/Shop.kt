package com.xuannguyen.phonewarranty.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

/** Shop identity printed on slips and labels. */
data class Shop(
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val terms: String = DEFAULT_TERMS,
    /** Bumped whenever the logo file changes so screens reload it. */
    val logoVersion: Long = 0,
    /** Transfer account for the VietQR on invoices; blank [bankBin] means no QR. */
    val bankBin: String = "",
    val bankAccount: String = "",
    val bankHolder: String = "",
) {
    val hasBank get() = bankBin.isNotBlank() && bankAccount.isNotBlank()
}

const val DEFAULT_TERMS = """1. Bảo hành phần cứng do lỗi nhà sản xuất trong thời hạn ghi trên phiếu.
2. Không bảo hành máy rơi vỡ, vào nước, cháy nổ, móp méo, tự ý tháo mở hoặc sửa ở nơi khác.
3. Không bảo hành phần mềm, tài khoản (iCloud, Google) và dữ liệu cá nhân.
4. IMEI và tem bảo hành phải còn nguyên vẹn, trùng khớp với phiếu.
5. Vui lòng mang theo phiếu này hoặc báo số điện thoại khi bảo hành."""

private val Context.shopStore by preferencesDataStore("shop")
private val NAME = stringPreferencesKey("name")
private val PHONE = stringPreferencesKey("phone")
private val ADDRESS = stringPreferencesKey("address")
private val TERMS = stringPreferencesKey("terms")
private val LOGO_VERSION = longPreferencesKey("logoVersion")
private val BANK_BIN = stringPreferencesKey("bankBin")
private val BANK_ACCOUNT = stringPreferencesKey("bankAccount")
private val BANK_HOLDER = stringPreferencesKey("bankHolder")

object ShopRepo {
    fun flow(context: Context): Flow<Shop> = context.shopStore.data.map {
        Shop(it[NAME].orEmpty(), it[PHONE].orEmpty(), it[ADDRESS].orEmpty(), it[TERMS] ?: DEFAULT_TERMS, it[LOGO_VERSION] ?: 0,
            it[BANK_BIN].orEmpty(), it[BANK_ACCOUNT].orEmpty(), it[BANK_HOLDER].orEmpty())
    }

    suspend fun save(context: Context, shop: Shop) {
        context.shopStore.edit {
            it[NAME] = shop.name.trim(); it[PHONE] = shop.phone.trim(); it[ADDRESS] = shop.address.trim(); it[TERMS] = shop.terms.trim()
            it[BANK_BIN] = shop.bankBin; it[BANK_ACCOUNT] = shop.bankAccount.filter(Char::isLetterOrDigit); it[BANK_HOLDER] = shop.bankHolder.trim().uppercase()
        }
    }

    fun logoFile(context: Context) = File(context.filesDir, "logo.png")

    fun loadLogo(context: Context): Bitmap? = logoFile(context).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    /** Copies the picked image, shrunk to at most 512px: big enough for print, small enough for backups. */
    suspend fun setLogo(context: Context, uri: Uri?) = withContext(Dispatchers.IO) {
        val file = logoFile(context)
        if (uri == null) file.delete()
        else {
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val scale = 512f / max(info.size.width, info.size.height)
                if (scale < 1f) decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        context.shopStore.edit { it[LOGO_VERSION] = System.currentTimeMillis() }
    }
}
