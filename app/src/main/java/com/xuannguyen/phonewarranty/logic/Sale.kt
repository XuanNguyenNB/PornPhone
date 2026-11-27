package com.xuannguyen.phonewarranty.logic

import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.DebtEntry

/**
 * Ledger rows for charging a customer (a sale or a repair). Fully paid leaves no rows; a partial payment
 * books the full amount as debt and the money handed over as the first payment, so history shows both.
 */
fun chargeEntries(
    customerId: Long, amount: Long, paid: Long, method: String, date: Long, note: String,
    deviceId: Long? = null, ticketId: Long? = null,
): List<DebtEntry> {
    require(amount >= 0 && paid >= 0) { "Số tiền không được âm" }
    require(paid <= amount) { "Khách trả nhiều hơn số phải trả" }
    if (paid == amount) return emptyList()
    val debt = DebtEntry(partyType = DebtEntry.CUSTOMER, partyId = customerId, amount = amount, deviceId = deviceId, ticketId = ticketId, date = date, note = note)
    if (paid == 0L) return listOf(debt)
    return listOf(debt, DebtEntry(partyType = DebtEntry.CUSTOMER, partyId = customerId, amount = -paid, method = method, deviceId = deviceId, ticketId = ticketId, date = date, note = "Trả trước"))
}

fun saleDebtEntries(customerId: Long, deviceId: Long, serial: String, price: Long, paid: Long, method: String, date: Long) =
    chargeEntries(customerId, price, paid, method, date, "Mua máy $serial", deviceId = deviceId)

/** A later payment against what the customer owes; can't exceed the balance. */
fun paymentEntry(customerId: Long, balance: Long, amount: Long, method: String, date: Long, note: String): DebtEntry {
    require(amount > 0) { "Nhập số tiền" }
    require(amount <= balance) { "Số tiền vượt quá số nợ hiện tại" }
    return DebtEntry(partyType = DebtEntry.CUSTOMER, partyId = customerId, amount = -amount, method = method, date = date, note = note.ifBlank { "Thanh toán" })
}

/** A cash-book row stamped now. Every place money changes hands writes one, so the day can be closed. */
fun cashEntry(
    amount: Long, method: String, kind: String,
    orderId: Long? = null, ticketId: Long? = null, customerId: Long? = null, deviceId: Long? = null, note: String = "",
) = CashEntry(
    day = today().toEpochDay(), at = System.currentTimeMillis(), amount = amount, method = method, kind = kind,
    orderId = orderId, ticketId = ticketId, customerId = customerId, deviceId = deviceId, note = note,
)
