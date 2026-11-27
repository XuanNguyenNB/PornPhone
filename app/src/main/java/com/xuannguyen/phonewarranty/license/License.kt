package com.xuannguyen.phonewarranty.license

import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Base64

/** Free plan: one phone (no multi-phone sync) and at most this many phones in stock. */
const val FREE_STOCK_LIMIT = 20

/**
 * Shops with a phone entered before this release get Pro free until [EARLY_SHOP_UNTIL], so nobody is locked out by an update.
 * shortcut: judged by Device.createdAt, which a CSV import can backdate; worst case is two free months. Store a first-seen
 * date in synced data if that ever matters.
 */
val EARLY_SHOP_CUTOFF: Long = LocalDateTime.of(2026, 10, 23, 0, 0).toInstant(ZoneOffset.ofHours(7)).toEpochMilli()
val EARLY_SHOP_UNTIL: LocalDate = LocalDate.of(2026, 12, 31)

/** Public half of ~/keys/pornphone-license.pem (tools/license.sh init). Codes are signed offline; nothing is checked online. */
const val LICENSE_PUBLIC_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEp/zTjhNf+bszvTdyQ5S7pPLs9feprelBKBeDmi2WlErNVecX9G3ofItZKIXRW6mlRG3Z+s95tkJrElM8PfnOzg=="

/** A Pro purchase: valid on every phone signed in to Google Drive as [email], through [expires] inclusive. */
data class License(val email: String, val expires: LocalDate)

sealed interface Plan {
    data object Free : Plan
    data class Pro(val until: LocalDate, val early: Boolean) : Plan
}

val Plan.isPro get() = this is Plan.Pro

/**
 * "PP1-<base64url payload>.<base64url DER signature>", payload "1|email|yyyy-MM-dd", ECDSA P-256 (tools/license.sh issue).
 * Null when anything is off. Whitespace is ignored: codes pasted from Zalo often wrap.
 */
fun parseLicense(code: String, publicKey: String = LICENSE_PUBLIC_KEY): License? = runCatching {
    val clean = code.filterNot(Char::isWhitespace)
    if (!clean.startsWith("PP1-")) return null
    val (body, sig) = clean.removePrefix("PP1-").split('.').takeIf { it.size == 2 } ?: return null
    val payload = Base64.getUrlDecoder().decode(body)
    val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKey)))
    val ok = Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(payload); verify(Base64.getUrlDecoder().decode(sig)) }
    if (!ok) return null
    val parts = String(payload, Charsets.UTF_8).split('|')
    if (parts.size != 3 || parts[0] != "1" || !parts[1].contains('@')) return null
    License(parts[1].lowercase(), LocalDate.parse(parts[2]))
}.getOrNull()

/** The better of a [license] that matches the connected Drive account and the early-shop gift. */
fun planFor(license: License?, driveEmail: String, oldestDeviceAt: Long?, today: LocalDate): Plan {
    val bought = license?.takeIf { it.email.equals(driveEmail.trim(), ignoreCase = true) && !today.isAfter(it.expires) }?.expires
    val gift = EARLY_SHOP_UNTIL.takeIf { oldestDeviceAt != null && oldestDeviceAt < EARLY_SHOP_CUTOFF && !today.isAfter(it) }
    return when {
        bought != null && (gift == null || !gift.isAfter(bought)) -> Plan.Pro(bought, early = false)
        gift != null -> Plan.Pro(gift, early = true)
        else -> Plan.Free
    }
}

fun canAddToStock(plan: Plan, stockCount: Int, adding: Int = 1) = plan.isPro || stockCount + adding <= FREE_STOCK_LIMIT

fun freeSlots(stockCount: Int) = (FREE_STOCK_LIMIT - stockCount).coerceAtLeast(0)

/** Why a pasted code doesn't unlock Pro here, in words the owner can act on; null when it does. */
fun activationError(code: String, driveEmail: String, today: LocalDate, publicKey: String = LICENSE_PUBLIC_KEY): String? {
    val license = parseLicense(code, publicKey) ?: return "Mã không đúng. Dán lại nguyên mã, bắt đầu bằng PP1-."
    return when {
        driveEmail.isBlank() -> "Kết nối Google Drive trong Sao lưu & đồng bộ trước: mã này dành cho ${license.email}."
        !license.email.equals(driveEmail.trim(), ignoreCase = true) -> "Mã này dành cho ${license.email}, máy đang kết nối Drive $driveEmail."
        today.isAfter(license.expires) -> "Mã đã hết hạn ngày ${license.expires.dayOfMonth}/${license.expires.monthValue}/${license.expires.year}."
        else -> null
    }
}
