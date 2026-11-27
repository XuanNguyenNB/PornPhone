package com.xuannguyen.phonewarranty.data

import androidx.room3.ColumnInfo
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.xuannguyen.phonewarranty.logic.newId

// Money is whole đồng (Long). Calendar dates are LocalDate.toEpochDay(); timestamps are epoch millis.
// Ids come from newId() so rows made on different phones of one shop never collide when synced.

@Entity
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val name: String,
    val sku: String = "",
    val brand: String = "",
    val model: String = "",
    val defaultImportPrice: Long = 0,
    val listPrice: Long = 0,
    val warrantyDays: Int = 180,
    val lowStock: Int = 0,
    val terms: String = "",
)

@Entity(
    indices = [
        Index("serialKey", unique = true), Index("imei2Key"),
        Index("customerId"), Index("categoryId"), Index("supplierId"),
    ],
)
data class Device(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val serial: String,
    val serialKey: String,
    val imei2: String = "",
    val imei2Key: String = "",
    val categoryId: Long? = null,
    val name: String,
    val importPrice: Long = 0,
    val salePrice: Long = 0,
    val warrantyDays: Int = 180,
    val createdAt: Long,
    val supplierId: Long? = null,
    val activatedOn: Long? = null,
    val customerId: Long? = null,
    val revokedAt: Long? = null,
    val note: String = "",
    // v2: used phones bought from customers, and add-ons sold with the phone.
    @ColumnInfo(defaultValue = "Nhập hàng") val source: String = SOURCE_STOCK,
    @ColumnInfo(defaultValue = "") val grade: String = "",
    val battery: Int? = null,
    @ColumnInfo(defaultValue = "") val inspection: String = "",
    @ColumnInfo(defaultValue = "") val coverage: String = "",
) {
    companion object {
        const val SOURCE_STOCK = "Nhập hàng"
        const val SOURCE_TRADE_IN = "Thu cũ"
    }
}

@Entity(indices = [Index("phone")])
data class Customer(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val name: String,
    val phone: String = "",
    val gender: String = "",
    val birthday: Long? = null,
    val address: String = "",
    val type: String = "Khách lẻ",
    val note: String = "",
)

@Entity
data class Supplier(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val name: String,
    val phone: String = "",
    val address: String = "",
    val note: String = "",
)

@Entity(indices = [Index("deviceId"), Index("customerId")])
data class RepairTicket(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val code: String,
    val deviceId: Long? = null,
    val serial: String = "",
    val customerId: Long? = null,
    val receivedOn: Long,
    val receiveMethod: String = "Tại cửa hàng",
    val issue: String = "",
    val condition: String = "",
    val accessories: String = "",
    val status: String = "Tiếp nhận",
    val expectedReturn: Long? = null,
    val laborFee: Long = 0,
    val underWarranty: Boolean = false,
    val closedOn: Long? = null,
    val note: String = "",
    val byUser: String? = null,
)

@Entity(indices = [Index("ticketId"), Index("partId")])
data class RepairItem(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val ticketId: Long,
    val description: String,
    val partId: Long? = null,
    val qty: Int = 1,
    val price: Long = 0,
    val cost: Long = 0,
)

@Entity
data class Part(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val name: String,
    val code: String = "",
    val price: Long = 0,
    val cost: Long = 0,
    val lowStock: Int = 0,
    @ColumnInfo(defaultValue = "Phụ kiện") val kind: String = KIND_ACCESSORY,
) {
    companion object {
        const val KIND_ACCESSORY = "Phụ kiện"
        const val KIND_SPARE = "Linh kiện"
    }
}

@Entity(indices = [Index("partId"), Index("ticketId")])
data class StockMove(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val partId: Long,
    val qty: Int,
    val type: String,
    val supplierId: Long? = null,
    val ticketId: Long? = null,
    val unitCost: Long = 0,
    val date: Long,
    val note: String = "",
)

/** amount > 0 adds debt, amount < 0 is a payment. Balance of a party = sum(amount). */
@Entity(indices = [Index("partyType", "partyId")])
data class DebtEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val partyType: String,
    val partyId: Long,
    val amount: Long,
    val method: String = "",
    val deviceId: Long? = null,
    val ticketId: Long? = null,
    val date: Long,
    val note: String = "",
) {
    companion object {
        const val CUSTOMER = "KH"
        const val SUPPLIER = "NCC"
    }
}

@Entity
data class MessageTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val title: String,
    val body: String,
)

data class DeviceRow(
    @Embedded val device: Device,
    val customerName: String?,
    val customerPhone: String?,
    val brand: String?,
)

data class CustomerRow(
    @Embedded val customer: Customer,
    val balance: Long,
    val deviceCount: Int,
    val spent: Long,
    val lastBuyDay: Long?,
)

data class TicketRow(
    @Embedded val ticket: RepairTicket,
    val customerName: String?,
    val customerPhone: String?,
    val deviceName: String?,
    val itemsPrice: Long,
    val itemsCost: Long,
)

// ---------- v2 ----------

/** Cash book: every đồng in (+) or out (−), so the day can be closed against the drawer. */
@Entity(indices = [Index("day"), Index("orderId"), Index("customerId")])
data class CashEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val day: Long,
    val at: Long,
    val amount: Long,
    val method: String,
    val kind: String,
    val orderId: Long? = null,
    val ticketId: Long? = null,
    val customerId: Long? = null,
    val deviceId: Long? = null,
    val note: String = "",
    val byUser: String? = null,
) {
    companion object {
        const val SALE = "Bán hàng"
        const val DEBT = "Thu nợ"
        const val REPAIR = "Sửa chữa"
        const val INSTALLMENT = "Trả góp"
        const val DEPOSIT = "Đặt cọc"
        const val DEPOSIT_REFUND = "Hoàn cọc"
        const val TRADE_IN = "Thu máy cũ"
        const val STOCK_IN = "Nhập hàng"
        const val OTHER = "Khác"
    }
}

@Entity(indices = [Index("customerId"), Index("day")])
data class SaleOrder(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val code: String,
    val customerId: Long? = null,
    val day: Long,
    val createdAt: Long,
    val discount: Long = 0,
    val deposit: Long = 0,
    val note: String = "",
    val byUser: String? = null,
)

/** kind is a [com.xuannguyen.phonewarranty.logic.LineKind] name. */
@Entity(indices = [Index("orderId"), Index("deviceId"), Index("partId")])
data class SaleLine(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val orderId: Long,
    val kind: String,
    val description: String,
    val qty: Int = 1,
    val price: Long,
    val cost: Long = 0,
    val deviceId: Long? = null,
    val partId: Long? = null,
    val extraDays: Int = 0,
)

@Entity(indices = [Index("orderId"), Index("customerId"), Index("dueOn")])
data class Installment(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val orderId: Long,
    val customerId: Long,
    val seq: Int,
    val periods: Int,
    val dueOn: Long,
    val amount: Long,
    val paid: Long = 0,
    val paidOn: Long? = null,
)

/** status is a [com.xuannguyen.phonewarranty.logic.DepositStatus] name. */
@Entity(indices = [Index("deviceId"), Index("customerId")])
data class Deposit(
    @PrimaryKey(autoGenerate = true) val id: Long = newId(),
    val deviceId: Long,
    val customerId: Long,
    val amount: Long,
    val method: String,
    val day: Long,
    val holdUntil: Long,
    val status: String,
    val orderId: Long? = null,
    val note: String = "",
    val byUser: String? = null,
)

@Entity
data class DayClose(
    @PrimaryKey val day: Long,
    val expectedCash: Long,
    val countedCash: Long,
    val closedAt: Long,
    val note: String = "",
    val byUser: String? = null,
)

data class LineRow(@Embedded val line: SaleLine, val orderDay: Long, val discount: Long)

data class PartRow(@Embedded val part: Part, val stock: Int)

data class InstallmentRow(
    @Embedded val item: Installment,
    val customerName: String?,
    val customerPhone: String?,
    val orderCode: String?,
    val deviceName: String?,
)

data class DepositRow(@Embedded val deposit: Deposit, val customerName: String?, val customerPhone: String?, val deviceName: String?, val serial: String?)

// ---------- v3: multi-device sync and users ----------
// byUser above is the display name of whoever made the record; names rarely change and it needs no join.

/** A local row changed and is not on Drive yet. Filled by triggers (see sync/Triggers.kt), never by DAOs. */
@Entity(primaryKeys = ["tbl", "rowId"])
data class SyncChange(val tbl: String, val rowId: Long, val at: Long)

/** Who changed a row last and when; decides which side wins when two phones edit the same row. Kept after a delete. */
@Entity(primaryKeys = ["tbl", "rowId"])
data class RowVersion(val tbl: String, val rowId: Long, val at: Long, val device: String)

/** Single row (id = 1). applying = 1 while rows from other phones are written, so triggers don't echo them back. */
@Entity
data class SyncFlag(@PrimaryKey val id: Int = 1, val applying: Int = 0, val device: String = "")

/** A row from another phone that could not be applied (same IMEI entered on two phones). The owner resolves it. */
@Entity
data class SyncConflict(@PrimaryKey val id: Long = newId(), val tbl: String, val rowId: Long, val row: String, val fromDevice: String, val reason: String, val at: Long)

/** Shop staff, synced to every phone. Role is OWNER or STAFF; the PIN is stored only as a PBKDF2 hash. */
@Entity
data class AppUser(
    @PrimaryKey val id: Long = newId(),
    val name: String,
    val role: String,
    val salt: String,
    val hash: String,
    val active: Boolean = true,
) {
    companion object {
        const val OWNER = "OWNER"
        const val STAFF = "STAFF"
    }
}
