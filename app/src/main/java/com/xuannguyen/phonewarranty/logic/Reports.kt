package com.xuannguyen.phonewarranty.logic

import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.LineRow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class ModelProfit(val name: String, val sold: Int, val revenue: Long, val profit: Long) {
    val marginPercent get() = if (revenue > 0) (profit * 100 / revenue).toInt() else 0
}

/** Sold, non-revoked phones grouped by category (or by name when uncategorized), most profit first. */
fun profitByModel(devices: List<DeviceRow>, categoryNames: Map<Long, String>, from: LocalDate, toExclusive: LocalDate): List<ModelProfit> {
    val range = from.toEpochDay() until toExclusive.toEpochDay()
    return devices.map { it.device }
        .filter { it.revokedAt == null && it.activatedOn != null && it.activatedOn in range }
        .groupBy { d -> d.categoryId?.let(categoryNames::get) ?: d.name.trim() }
        .map { (name, ds) -> ModelProfit(name, ds.size, ds.sumOf { it.salePrice }, ds.sumOf { it.salePrice - it.importPrice }) }
        .sortedByDescending { it.profit }
}

data class TopItem(val name: String, val qty: Int, val revenue: Long)

fun topAccessories(lines: List<LineRow>, from: LocalDate, toExclusive: LocalDate, limit: Int = 10): List<TopItem> {
    val range = from.toEpochDay() until toExclusive.toEpochDay()
    return lines.filter { it.orderDay in range && it.line.kind == LineKind.ACCESSORY.name }
        .groupBy { it.line.partId?.toString() ?: it.line.description }
        .map { (_, ls) -> TopItem(ls.first().line.description, ls.sumOf { it.line.qty }, ls.sumOf { it.line.price * it.line.qty }) }
        .sortedByDescending { it.qty }
        .take(limit)
}

data class AgingBucket(val label: String, val count: Int, val capital: Long)

fun stockAgeDays(createdAt: Long, today: LocalDate): Long =
    today.toEpochDay() - Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

/** Unsold phones by how long they've sat in stock: money tied up the longest shows first. */
fun stockAging(devices: List<DeviceRow>, today: LocalDate): Pair<List<AgingBucket>, List<DeviceRow>> {
    val stock = devices.filter { it.device.activatedOn == null && it.device.revokedAt == null }
        .sortedBy { it.device.createdAt }
    val bounds = listOf("0–30 ngày" to 0L..30L, "31–60 ngày" to 31L..60L, "61–90 ngày" to 61L..90L, "Trên 90 ngày" to 91L..Long.MAX_VALUE)
    val buckets = bounds.map { (label, r) ->
        val ds = stock.filter { stockAgeDays(it.device.createdAt, today) in r }
        AgingBucket(label, ds.size, ds.sumOf { it.device.importPrice })
    }
    return buckets to stock
}

data class DayCloseSummary(
    val cashIn: Long, val cashOut: Long, val transferIn: Long, val transferOut: Long,
    /** Net per kind ("Bán hàng", "Thu nợ"…), largest movement first. */
    val byKind: List<Pair<String, Long>>,
) {
    val cashNet get() = cashIn - cashOut
    val transferNet get() = transferIn - transferOut
}

const val CASH = "Tiền mặt"

fun dayCloseSummary(entries: List<CashEntry>): DayCloseSummary {
    val cash = entries.filter { it.method == CASH }
    val transfer = entries.filter { it.method != CASH }
    return DayCloseSummary(
        cashIn = cash.filter { it.amount > 0 }.sumOf { it.amount },
        cashOut = -cash.filter { it.amount < 0 }.sumOf { it.amount },
        transferIn = transfer.filter { it.amount > 0 }.sumOf { it.amount },
        transferOut = -transfer.filter { it.amount < 0 }.sumOf { it.amount },
        byKind = entries.groupBy { it.kind }.map { (k, es) -> k to es.sumOf { it.amount } }.sortedByDescending { kotlin.math.abs(it.second) },
    )
}

/** Plain-text day summary to send the owner over Zalo. */
fun dayCloseText(shop: String, day: Long, s: DayCloseSummary, counted: Long?): String = buildString {
    appendLine("CHỐT SỔ ${day(day)}" + if (shop.isNotBlank()) " · $shop" else "")
    appendLine("Tiền mặt: thu ${money(s.cashIn)}, chi ${money(s.cashOut)}, còn ${money(s.cashNet)}")
    appendLine("Chuyển khoản: thu ${money(s.transferIn)}, chi ${money(s.transferOut)}, còn ${money(s.transferNet)}")
    s.byKind.forEach { (k, v) -> appendLine("• $k: ${money(v)}") }
    if (counted != null) append("Tiền mặt đếm được ${money(counted)} · chênh lệch ${money(counted - s.cashNet)}")
}.trimEnd()
