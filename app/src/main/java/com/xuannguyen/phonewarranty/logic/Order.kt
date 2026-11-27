package com.xuannguyen.phonewarranty.logic

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** What a sale line is. Trade-in lines carry a positive price that is *deducted* from the order. */
enum class LineKind(val label: String) {
    DEVICE("Máy"),
    ACCESSORY("Phụ kiện"),
    PLAN("Bảo hành mở rộng"),
    SERVICE("Dịch vụ"),
    TRADE_IN("Thu máy cũ");

    companion object { fun of(name: String) = entries.firstOrNull { it.name == name } ?: SERVICE }
}

/** Minimal line data the totals need; the UI cart and stored SaleLine both map to it. */
data class LineAmount(val kind: LineKind, val qty: Int, val price: Long, val cost: Long)

data class OrderTotals(
    /** Everything sold, before trade-in and discount. */
    val subtotal: Long,
    val tradeIn: Long,
    val discount: Long,
    val deposit: Long,
    /** Customer pays this now (negative: the shop pays the customer, e.g. trade-in worth more). */
    val due: Long,
    /** Revenue excludes trade-ins (a purchase, not a sale) and is net of discount. */
    val revenue: Long,
    val cost: Long,
) {
    val profit get() = revenue - cost
}

fun orderTotals(lines: List<LineAmount>, discount: Long, deposit: Long): OrderTotals {
    val sold = lines.filter { it.kind != LineKind.TRADE_IN }
    val subtotal = sold.sumOf { it.price * it.qty }
    val tradeIn = lines.filter { it.kind == LineKind.TRADE_IN }.sumOf { it.price * it.qty }
    return OrderTotals(
        subtotal = subtotal, tradeIn = tradeIn, discount = discount, deposit = deposit,
        due = subtotal - tradeIn - discount - deposit,
        revenue = subtotal - discount,
        cost = sold.sumOf { it.cost * it.qty },
    )
}

/** "DH261021001": order prefix, date, running number of the day. */
fun orderCode(day: LocalDate, todaysCount: Int): String =
    "DH" + day.format(DateTimeFormatter.ofPattern("yyMMdd")) + (todaysCount + 1).toString().padStart(3, '0')

/** Ready-made extended-warranty products; price is editable at sale time. */
data class WarrantyPlan(val name: String, val extraDays: Int, val coverage: String, val suggestedPrice: Long)

val WARRANTY_PLANS = listOf(
    WarrantyPlan("Gia hạn bảo hành +6 tháng", 180, "", 300_000),
    WarrantyPlan("Gia hạn bảo hành +12 tháng", 365, "", 500_000),
    WarrantyPlan("Bảo hành rơi vỡ / vào nước 6 tháng", 0, "Rơi vỡ, vào nước 6 tháng (1 lần)", 600_000),
)
