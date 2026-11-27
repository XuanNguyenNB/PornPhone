package com.xuannguyen.phonewarranty.logic

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Repair ticket lifecycle, in the order a ticket usually moves through it. */
enum class RepairStatus(val label: String, val closed: Boolean = false) {
    RECEIVED("Tiếp nhận"),
    REPAIRING("Đang sửa"),
    SENT_TO_BRAND("Gửi hãng"),
    READY("Sửa xong"),
    RETURNED("Đã trả máy", closed = true),
    RETURNED_UNFIXED("Trả nguyên trạng", closed = true),
    CANCELLED("Đã hủy", closed = true);

    companion object {
        fun of(label: String) = entries.firstOrNull { it.label == label } ?: RECEIVED
        val open = entries.filter { !it.closed }
    }
}

val RECEIVE_METHODS = listOf("Tại cửa hàng", "KTV đến tận nơi", "Gửi bưu điện")

/** "SC2610210003": prefix, date, running number of the day; readable over the phone. */
fun repairCode(day: LocalDate, todaysCount: Int): String =
    "SC" + day.format(DateTimeFormatter.ofPattern("yyMMdd")) + (todaysCount + 1).toString().padStart(3, '0')

/** What the customer pays. Under warranty the parts are free but labor (if any) is still charged. */
fun repairCharge(laborFee: Long, itemsPrice: Long, underWarranty: Boolean): Long =
    laborFee + if (underWarranty) 0 else itemsPrice

/** Days past the promised return date for a ticket still open; 0 when on time, closed or no date set. */
fun overdueDays(expectedReturn: Long?, closed: Boolean, today: LocalDate): Long =
    if (closed || expectedReturn == null) 0 else (today.toEpochDay() - expectedReturn).coerceAtLeast(0)

fun repairProfit(laborFee: Long, itemsPrice: Long, itemsCost: Long, underWarranty: Boolean): Long =
    repairCharge(laborFee, itemsPrice, underWarranty) - itemsCost
