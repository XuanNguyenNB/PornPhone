package com.xuannguyen.phonewarranty.logic

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** "23500000" -> "23.500.000" (Vietnamese thousands separator). */
fun groupDigits(digits: String): String = digits.reversed().chunked(3).joinToString(".").reversed()

/** 23500000 -> "23.500.000đ" */
fun money(amount: Long): String = (if (amount < 0) "-" else "") + groupDigits(kotlin.math.abs(amount).toString()) + "đ"

/** "0912345678" -> "0912 345 678"; anything that isn't a 10-digit local number is shown as typed. */
fun phoneDisplay(phone: String): String =
    if (phone.length == 10 && phone.all(Char::isDigit)) "${phone.take(4)} ${phone.substring(4, 7)} ${phone.substring(7)}" else phone

/** IMEI in its printed grouping "86 602408 923189 1" (reporting body, TAC rest, serial, check digit), easy to read aloud. */
fun imeiDisplay(code: String): String =
    if (code.length == 15 && code.all(Char::isDigit)) "${code.take(2)} ${code.substring(2, 8)} ${code.substring(8, 14)} ${code.last()}" else code

/** Compact amount for tight spots: 23500000 -> "23,5 tr", 1200000000 -> "1,2 tỷ", 500000 -> "500k". */
fun moneyShort(amount: Long): String {
    val a = kotlin.math.abs(amount)
    val sign = if (amount < 0) "-" else ""
    fun one(v: Double) = String.format(java.util.Locale.ROOT, "%.1f", v).removeSuffix(".0").replace('.', ',')
    return sign + when {
        a >= 1_000_000_000 -> one(a / 1e9) + " tỷ"
        a >= 1_000_000 -> one(a / 1e6) + " tr"
        a >= 1_000 -> "${a / 1000}k"
        else -> "${a}đ"
    }
}

/** Accepts "23.500.000", "23,500,000đ", "23500000"; null when there are no digits. */
fun parseMoney(text: String): Long? = text.filter { it.isDigit() }.takeIf { it.isNotEmpty() }?.toLongOrNull()

fun day(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dateFormat)

fun LocalDate.text(): String = format(dateFormat)

fun millisToDay(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().format(dateFormat)

fun today(): LocalDate = LocalDate.now()

/** Due-date wording: "hôm nay", "còn 3 ngày", "trễ 2 ngày". */
fun relativeDays(epochDay: Long, today: LocalDate): String = when (val diff = epochDay - today.toEpochDay()) {
    0L -> "hôm nay"
    1L -> "ngày mai"
    in 2..Long.MAX_VALUE -> "còn $diff ngày"
    else -> "trễ ${-diff} ngày"
}
