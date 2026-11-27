package com.xuannguyen.phonewarranty.logic

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class WarrantyStatus(val label: String) {
    INACTIVE("Trong kho"),
    ACTIVE("Đang bảo hành"),
    EXPIRING("Sắp hết hạn"),
    EXPIRED("Hết hạn"),
    REVOKED("Đã thu hồi"),
}

const val EXPIRING_DAYS = 7L

/** First day the device is no longer covered: sold on day D with N days covers D .. D+N-1. */
fun expiresOn(activatedOn: Long, warrantyDays: Int): LocalDate =
    LocalDate.ofEpochDay(activatedOn).plusDays(warrantyDays.toLong())

fun daysLeft(activatedOn: Long, warrantyDays: Int, today: LocalDate): Long =
    ChronoUnit.DAYS.between(today, expiresOn(activatedOn, warrantyDays)).coerceAtLeast(0)

fun warrantyStatus(activatedOn: Long?, warrantyDays: Int, revoked: Boolean, today: LocalDate): WarrantyStatus {
    if (revoked) return WarrantyStatus.REVOKED
    if (activatedOn == null) return WarrantyStatus.INACTIVE
    val left = daysLeft(activatedOn, warrantyDays, today)
    return when {
        left == 0L -> WarrantyStatus.EXPIRED
        left <= EXPIRING_DAYS -> WarrantyStatus.EXPIRING
        else -> WarrantyStatus.ACTIVE
    }
}

/** Lookup key for serials/IMEIs: case and separators ("70139/R5XN 12206") must not matter. */
fun codeKey(code: String): String = code.filter { it.isLetterOrDigit() }.uppercase()
