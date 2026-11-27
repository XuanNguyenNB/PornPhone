package com.xuannguyen.phonewarranty.logic

import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.LineRow
import com.xuannguyen.phonewarranty.data.PartRow
import com.xuannguyen.phonewarranty.data.TicketRow
import java.time.LocalDate

data class PeriodReport(
    val sold: Int,
    val saleRevenue: Long,
    val saleCost: Long,
    val repairs: Int,
    val repairRevenue: Long,
    val repairCost: Long,
    val accessoryRevenue: Long = 0,
    val accessoryCost: Long = 0,
    /** Extended warranty plans and services sold on orders. */
    val otherRevenue: Long = 0,
    val discount: Long = 0,
) {
    val revenue get() = saleRevenue + repairRevenue + accessoryRevenue + otherRevenue - discount
    val cost get() = saleCost + repairCost + accessoryCost
    val profit get() = revenue - cost
}

/**
 * Sales count on their sale day, repairs on the day the phone went back to the customer.
 * Revoked units are left out: a swap revokes the old unit and moves its sale to the new one.
 */
fun periodReport(devices: List<DeviceRow>, tickets: List<TicketRow>, from: LocalDate, toExclusive: LocalDate, lines: List<LineRow> = emptyList()): PeriodReport {
    val range = from.toEpochDay() until toExclusive.toEpochDay()
    val sales = devices.map { it.device }.filter { it.revokedAt == null && it.activatedOn != null && it.activatedOn in range }
    val orderLines = lines.filter { it.orderDay in range }
    val repairs = tickets.filter { it.ticket.status == RepairStatus.RETURNED.label && it.ticket.closedOn?.let { d -> d in range } == true }
    return PeriodReport(
        sold = sales.size,
        saleRevenue = sales.sumOf { it.salePrice },
        saleCost = sales.sumOf { it.importPrice },
        repairs = repairs.size,
        repairRevenue = repairs.sumOf { repairCharge(it.ticket.laborFee, it.itemsPrice, it.ticket.underWarranty) },
        repairCost = repairs.sumOf { it.itemsCost },
        accessoryRevenue = orderLines.filter { it.line.kind == LineKind.ACCESSORY.name }.sumOf { it.line.price * it.line.qty },
        accessoryCost = orderLines.filter { it.line.kind == LineKind.ACCESSORY.name }.sumOf { it.line.cost * it.line.qty },
        otherRevenue = orderLines.filter { it.line.kind == LineKind.PLAN.name || it.line.kind == LineKind.SERVICE.name }.sumOf { it.line.price * it.line.qty },
        // Each line carries its order's discount; count it once per order.
        discount = orderLines.distinctBy { it.line.orderId }.sumOf { it.discount },
    )
}

/** Money tied up in accessories and spare parts on the shelf. A negative count (sold before stock-in was entered) adds nothing. */
fun partsStockValue(parts: List<PartRow>): Long = parts.sumOf { it.stock.coerceAtLeast(0).toLong() * it.part.cost }

data class Dashboard(
    val statusCounts: Map<WarrantyStatus, Int>,
    val today: PeriodReport,
    val month: PeriodReport,
    val lastMonth: PeriodReport,
    val stockCount: Int,
    val stockValue: Long,
    val openRepairs: Int,
    val readyRepairs: Int,
    /** Soonest to expire first: the shop calls these customers for a check-up before coverage ends. */
    val expiringSoon: List<DeviceRow>,
)

fun dashboard(devices: List<DeviceRow>, tickets: List<TicketRow>, today: LocalDate, lines: List<LineRow> = emptyList()): Dashboard {
    val withStatus = devices.map { it to warrantyStatus(it.device.activatedOn, it.device.warrantyDays, it.device.revokedAt != null, today) }
    val stock = withStatus.filter { it.second == WarrantyStatus.INACTIVE }.map { it.first.device }
    val monthStart = today.withDayOfMonth(1)
    return Dashboard(
        statusCounts = WarrantyStatus.entries.associateWith { s -> withStatus.count { it.second == s } },
        today = periodReport(devices, tickets, today, today.plusDays(1), lines),
        month = periodReport(devices, tickets, monthStart, monthStart.plusMonths(1), lines),
        lastMonth = periodReport(devices, tickets, monthStart.minusMonths(1), monthStart, lines),
        stockCount = stock.size,
        stockValue = stock.sumOf { it.importPrice },
        openRepairs = tickets.count { !RepairStatus.of(it.ticket.status).closed },
        readyRepairs = tickets.count { it.ticket.status == RepairStatus.READY.label },
        expiringSoon = withStatus.filter { it.second == WarrantyStatus.EXPIRING }.map { it.first }
            .sortedBy { expiresOn(it.device.activatedOn!!, it.device.warrantyDays) },
    )
}
