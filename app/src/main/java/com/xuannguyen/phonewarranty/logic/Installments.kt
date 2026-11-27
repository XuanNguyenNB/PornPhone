package com.xuannguyen.phonewarranty.logic

import java.time.LocalDate
import kotlin.math.roundToLong

data class PlannedInstallment(val seq: Int, val dueOn: LocalDate, val amount: Long)

fun installmentFee(principal: Long, feePercent: Double): Long = (principal * feePercent / 100).roundToLong()

/**
 * Splits [principal] + fee into [months] monthly payments. Each is rounded up to a thousand đồng so amounts
 * are easy to hand over; the last one takes what's left (smaller), never more than the total.
 */
fun installmentSchedule(principal: Long, months: Int, firstDue: LocalDate, feePercent: Double = 0.0): List<PlannedInstallment> {
    require(months >= 1) { "Số kỳ phải từ 1" }
    require(principal > 0) { "Không còn tiền để trả góp" }
    val total = principal + installmentFee(principal, feePercent)
    var per = ((total + months - 1) / months + 999) / 1000 * 1000
    // Tiny totals: rounding up could leave nothing for the last kỳ. Then round down and let the last absorb it.
    if (per * (months - 1) >= total) per = total / months / 1000 * 1000
    return (0 until months).map { i ->
        val amount = if (i == months - 1) total - per * (months - 1) else per
        PlannedInstallment(i + 1, firstDue.plusMonths(i.toLong()), amount)
    }
}

/** Outstanding part of one installment, oldest first, for [allocatePayment]. */
data class Open(val id: Long, val remaining: Long)

/**
 * Applies a payment to installments in due order. Returns how much goes to each, plus any leftover
 * (paying more than everything owed).
 */
fun allocatePayment(open: List<Open>, payment: Long): Pair<Map<Long, Long>, Long> {
    var left = payment
    val applied = LinkedHashMap<Long, Long>()
    for (o in open) {
        if (left <= 0) break
        val take = minOf(left, o.remaining)
        if (take > 0) { applied[o.id] = take; left -= take }
    }
    return applied to left
}

/**
 * A payment taken on the customer screen: debt that isn't an installment is settled first, the rest pays the open
 * periods oldest first, so the debt balance and the installment list never disagree.
 */
fun debtPaymentToInstallments(balance: Long, open: List<Open>, payment: Long): Map<Long, Long> =
    allocatePayment(open, payment - (balance - open.sumOf { it.remaining }).coerceAtLeast(0)).first

enum class InstallmentState(val label: String) { PAID("Đã trả"), OVERDUE("Quá hạn"), DUE_SOON("Sắp đến hạn"), UPCOMING("Chưa tới") }

const val DUE_SOON_DAYS = 2L

fun installmentState(dueOn: Long, amount: Long, paid: Long, today: LocalDate): InstallmentState = when {
    paid >= amount -> InstallmentState.PAID
    today.toEpochDay() > dueOn -> InstallmentState.OVERDUE
    dueOn - today.toEpochDay() <= DUE_SOON_DAYS -> InstallmentState.DUE_SOON
    else -> InstallmentState.UPCOMING
}

/** Zalo/SMS reminder text for one installment. */
fun installmentMessage(customer: String, device: String, seq: Int, periods: Int, amount: Long, dueOn: Long, shop: String): String =
    "Chào ${customer.ifBlank { "anh/chị" }}, kỳ $seq/$periods trả góp $device là ${money(amount)}, đến hạn ngày ${day(dueOn)}." +
        if (shop.isNotBlank()) " Cảm ơn anh/chị! — $shop" else " Cảm ơn anh/chị!"
