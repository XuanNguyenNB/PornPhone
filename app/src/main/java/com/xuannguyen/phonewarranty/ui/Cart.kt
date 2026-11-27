package com.xuannguyen.phonewarranty.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.room3.withWriteTransaction
import com.xuannguyen.phonewarranty.data.AppDatabase
import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.Deposit
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.data.Installment
import com.xuannguyen.phonewarranty.data.SaleLine
import com.xuannguyen.phonewarranty.data.SaleOrder
import com.xuannguyen.phonewarranty.data.StockMove
import com.xuannguyen.phonewarranty.logic.DepositStatus
import com.xuannguyen.phonewarranty.logic.LineAmount
import com.xuannguyen.phonewarranty.logic.LineKind
import com.xuannguyen.phonewarranty.logic.OrderTotals
import com.xuannguyen.phonewarranty.logic.PlannedInstallment
import com.xuannguyen.phonewarranty.logic.cashEntry
import com.xuannguyen.phonewarranty.logic.chargeEntries
import com.xuannguyen.phonewarranty.logic.installmentFee
import com.xuannguyen.phonewarranty.logic.installmentSchedule
import com.xuannguyen.phonewarranty.logic.orderCode
import com.xuannguyen.phonewarranty.logic.orderTotals
import com.xuannguyen.phonewarranty.logic.parseMoney
import com.xuannguyen.phonewarranty.logic.today

/**
 * One line in the cart. [device] is the phone sold (DEVICE), the phone a plan applies to (PLAN), or the
 * not-yet-saved used phone being bought (TRADE_IN, id 0 until the order is saved).
 */
data class CartLine(
    val key: Long,
    val kind: LineKind,
    val description: String,
    val qty: Int,
    val price: Long,
    val cost: Long,
    val device: Device? = null,
    val partId: Long? = null,
    val extraDays: Int = 0,
    val coverage: String = "",
    val stock: Int = Int.MAX_VALUE,
)

enum class PayMode(val label: String) { FULL("Trả đủ"), PARTIAL("Trả một phần"), INSTALLMENT("Trả góp") }

/**
 * The order being built. Process-wide on purpose: the seller hops to "thu máy cũ" or the scanner and
 * comes back, and Navigation 3 only keeps rememberSaveable state for screens that are off-screen.
 */
object Cart {
    val lines = mutableStateListOf<CartLine>()
    val customer = CustomerChoice()
    var discount by mutableStateOf("")
    var mode by mutableStateOf(PayMode.FULL)
    var paid by mutableStateOf("")
    var method by mutableStateOf(PAY_METHODS.first())
    var months by mutableStateOf(6)
    var feePercent by mutableStateOf(0.0)
    var firstDue by mutableStateOf(today().plusMonths(1).toEpochDay())
    var deposit by mutableStateOf<Deposit?>(null)
    private var nextKey = 1L

    val isEmpty get() = lines.isEmpty() && customer.isEmpty

    fun clear() {
        lines.clear(); customer.picked = null; customer.query = ""; customer.newName = ""; customer.newPhone = ""
        discount = ""; mode = PayMode.FULL; paid = ""; method = PAY_METHODS.first(); months = 6; feePercent = 0.0
        firstDue = today().plusMonths(1).toEpochDay(); deposit = null
    }

    fun add(line: CartLine) { lines += line.copy(key = nextKey++) }

    fun addDevice(d: Device) {
        if (lines.none { it.device?.id == d.id && it.kind == LineKind.DEVICE }) add(CartLine(0, LineKind.DEVICE, d.name, 1, d.salePrice, d.importPrice, device = d))
    }

    fun addPart(id: Long, name: String, price: Long, cost: Long, stock: Int) {
        val i = lines.indexOfFirst { it.partId == id }
        if (i >= 0) lines[i] = lines[i].copy(qty = lines[i].qty + 1) else add(CartLine(0, LineKind.ACCESSORY, name, 1, price, cost, partId = id, stock = stock))
    }

    fun setQty(key: Long, qty: Int) {
        val i = lines.indexOfFirst { it.key == key }
        if (i < 0) return
        if (qty <= 0) lines.removeAt(i) else lines[i] = lines[i].copy(qty = qty)
    }

    fun setPrice(key: Long, price: Long) {
        val i = lines.indexOfFirst { it.key == key }
        if (i >= 0) lines[i] = lines[i].copy(price = price)
    }

    /** Removing a phone also removes the plans attached to it. */
    fun remove(key: Long) {
        val line = lines.firstOrNull { it.key == key } ?: return
        lines.remove(line)
        if (line.kind == LineKind.DEVICE) lines.removeAll { it.kind == LineKind.PLAN && it.device?.id == line.device?.id }
    }

    fun totals(): OrderTotals = orderTotals(lines.map { LineAmount(it.kind, it.qty, it.price, it.cost) }, parseMoney(discount) ?: 0, deposit?.amount ?: 0)

    /** The fee is income for the shop, so it becomes a service line rather than a hidden markup. */
    fun installmentFeeAmount(): Long = if (mode == PayMode.INSTALLMENT && feePercent > 0) installmentFee((totals().due - (parseMoney(paid) ?: 0)).coerceAtLeast(0), feePercent) else 0

    fun paidNow(): Long = when (mode) {
        PayMode.FULL -> totals().due
        else -> parseMoney(paid) ?: 0
    }

    fun schedule(): List<PlannedInstallment> {
        val rest = totals().due + installmentFeeAmount() - paidNow()
        return if (mode == PayMode.INSTALLMENT && rest > 0) installmentSchedule(rest, months, java.time.LocalDate.ofEpochDay(firstDue)) else emptyList()
    }

    fun error(): String? {
        val t = totals()
        val needsCustomer = lines.any { it.kind == LineKind.DEVICE } || mode != PayMode.FULL
        return when {
            lines.none { it.kind != LineKind.TRADE_IN } -> "Thêm máy hoặc phụ kiện vào đơn"
            needsCustomer && customer.isEmpty -> "Chọn hoặc nhập khách hàng (để kích hoạt bảo hành / ghi nợ)"
            lines.any { it.kind == LineKind.ACCESSORY && it.qty > it.stock } -> "Có phụ kiện bán nhiều hơn số tồn"
            mode != PayMode.FULL && paidNow() > t.due -> "Khách đưa nhiều hơn số phải trả"
            mode == PayMode.INSTALLMENT && t.due - paidNow() <= 0 -> "Không còn tiền để trả góp"
            else -> null
        }
    }

    /**
     * Saves everything in one transaction: order + lines, trade-ins into stock, warranty activation (plus extended
     * days/coverage), accessory stock out, debt, installments, cash book, and marks the deposit used.
     */
    suspend fun save(db: AppDatabase): Long = db.withWriteTransaction {
        val now = today()
        val day = now.toEpochDay()
        // Fee and schedule are worked out on the pre-fee total; the fee then becomes a line, so totals().due includes it.
        val fee = installmentFeeAmount()
        val plan = schedule()
        if (fee > 0) add(CartLine(0, LineKind.SERVICE, "Phí trả góp ${feePercent.toString().removeSuffix(".0")}%", 1, fee, 0))
        val t = totals()
        val customerId = customer.resolve(db)
        val code = orderCode(now, db.orders().countOn(day))
        val orderId = db.orders().insert(SaleOrder(code = code, customerId = customerId, day = day, createdAt = System.currentTimeMillis(), discount = t.discount, deposit = t.deposit))

        val stored = lines.map { l ->
            val deviceId = when {
                // A phone the shop sold before keeps its record (and repair history); a new one is inserted.
                l.kind == LineKind.TRADE_IN && l.device != null && db.devices().get(l.device.id) != null -> l.device.id.also { db.devices().update(l.device.copy(createdAt = System.currentTimeMillis())) }
                l.kind == LineKind.TRADE_IN && l.device != null -> db.devices().insert(l.device.copy(createdAt = System.currentTimeMillis()))
                else -> l.device?.id
            }
            SaleLine(orderId = orderId, kind = l.kind.name, description = l.description, qty = l.qty, price = l.price, cost = l.cost, deviceId = deviceId, partId = l.partId, extraDays = l.extraDays)
        }
        db.orders().insertLines(stored)

        for (l in lines.filter { it.kind == LineKind.DEVICE }) {
            val d = db.devices().get(l.device!!.id) ?: continue
            val plans = lines.filter { it.kind == LineKind.PLAN && it.device?.id == d.id }
            db.devices().update(d.copy(
                activatedOn = day, customerId = customerId, salePrice = l.price, revokedAt = null,
                warrantyDays = d.warrantyDays + plans.sumOf { it.extraDays },
                coverage = listOf(d.coverage).plus(plans.map { it.coverage }).filter(String::isNotBlank).joinToString("; "),
            ))
        }
        for (l in lines.filter { it.kind == LineKind.ACCESSORY && it.partId != null }) {
            db.parts().insertMove(StockMove(partId = l.partId!!, qty = -l.qty, type = "Bán", unitCost = l.cost, date = day, note = code))
        }

        val paidNow = paidNow()
        val due = t.due
        val firstPhone = lines.firstOrNull { it.kind == LineKind.DEVICE }?.device?.id
        if (customerId != null && due > 0 && paidNow < due) {
            chargeEntries(customerId, due, paidNow, method, day, "Đơn $code").forEach { entry -> db.debts().insert(entry.copy(deviceId = firstPhone)) }
        }
        if (customerId != null && plan.isNotEmpty()) {
            db.installments().insertAll(plan.map { Installment(orderId = orderId, customerId = customerId, seq = it.seq, periods = plan.size, dueOn = it.dueOn.toEpochDay(), amount = it.amount) })
        }
        when {
            due < 0 -> db.cash().insert(cashEntry(due, method, CashEntry.TRADE_IN, orderId = orderId, customerId = customerId, note = "Bù tiền thu máy cũ · $code"))
            paidNow > 0 -> db.cash().insert(cashEntry(paidNow, method, CashEntry.SALE, orderId = orderId, customerId = customerId, note = code))
        }
        deposit?.let { db.deposits().update(it.copy(status = DepositStatus.USED.name, orderId = orderId)) }
        orderId
    }
}
