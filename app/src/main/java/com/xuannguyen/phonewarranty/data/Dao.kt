package com.xuannguyen.phonewarranty.data

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Update
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

private const val DEVICE_ROW = """
    SELECT d.*, c.name AS customerName, c.phone AS customerPhone, cat.brand AS brand
    FROM Device d
    LEFT JOIN Customer c ON c.id = d.customerId
    LEFT JOIN Category cat ON cat.id = d.categoryId"""

@Dao
interface DeviceDao {
    @Query("$DEVICE_ROW ORDER BY d.createdAt DESC")
    fun observeRows(): Flow<List<DeviceRow>>

    @Query("$DEVICE_ROW WHERE d.id = :id")
    fun observeRow(id: Long): Flow<DeviceRow?>

    @Query("SELECT * FROM Device WHERE id = :id")
    suspend fun get(id: Long): Device?

    @Query("SELECT * FROM Device WHERE serialKey IN (:keys) OR (imei2Key != '' AND imei2Key IN (:keys))")
    suspend fun findByKeys(keys: List<String>): List<Device>

    /** *#06# on Samsung shows only "R5XN12206" while the stored serial may be "70139/R5XN12206". */
    @Query("SELECT * FROM Device WHERE serialKey LIKE '%' || :suffix")
    suspend fun findBySerialSuffix(suffix: String): List<Device>

    /** Unsold, non-revoked units a broken sold unit can be swapped for. */
    @Query("SELECT * FROM Device WHERE activatedOn IS NULL AND revokedAt IS NULL AND id != :exceptId ORDER BY name")
    fun observeInStock(exceptId: Long): Flow<List<Device>>

    /** Same "in stock" as WarrantyStatus.INACTIVE: not sold, not revoked. The free plan caps this. */
    @Query("SELECT COUNT(*) FROM Device WHERE activatedOn IS NULL AND revokedAt IS NULL")
    suspend fun stockCount(): Int

    @Query("SELECT COUNT(*) FROM Device WHERE activatedOn IS NULL AND revokedAt IS NULL")
    fun observeStockCount(): Flow<Int>

    /** Decides the early-shop gift (license/License.kt). */
    @Query("SELECT MIN(createdAt) FROM Device")
    suspend fun oldestCreatedAt(): Long?

    @Query("SELECT MIN(createdAt) FROM Device")
    fun observeOldestCreatedAt(): Flow<Long?>

    @Insert
    suspend fun insert(device: Device): Long

    @Update
    suspend fun update(device: Device)

    @Delete
    suspend fun delete(device: Device)

    @Query("SELECT COUNT(*) FROM RepairTicket WHERE deviceId = :id")
    suspend fun repairCount(id: Long): Int
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM Category ORDER BY name")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM Category WHERE id = :id")
    suspend fun get(id: Long): Category?

    @Upsert
    suspend fun upsert(category: Category): Long

    @Delete
    suspend fun delete(category: Category)

    @Query("UPDATE Device SET categoryId = NULL WHERE categoryId = :id")
    suspend fun detachDevices(id: Long)
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM Customer WHERE name LIKE '%' || :q || '%' OR phone LIKE '%' || :q || '%' ORDER BY name LIMIT 30")
    fun search(q: String): Flow<List<Customer>>

    @Query("SELECT * FROM Customer WHERE id = :id")
    suspend fun get(id: Long): Customer?

    @Insert
    suspend fun insert(customer: Customer): Long

    @Query("SELECT * FROM Customer WHERE phone = :phone LIMIT 1")
    suspend fun findByPhone(phone: String): Customer?

    @Query("SELECT * FROM Customer WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByName(name: String): Customer?
}

@Dao
interface DebtDao {
    @Insert
    suspend fun insert(entry: DebtEntry): Long

    @Query("SELECT COALESCE(SUM(amount), 0) FROM DebtEntry WHERE partyType = :type AND partyId = :id")
    fun observeBalance(type: String, id: Long): Flow<Long>
}

private const val CUSTOMER_ROW = """
    SELECT c.*,
        COALESCE((SELECT SUM(amount) FROM DebtEntry WHERE partyType = 'KH' AND partyId = c.id), 0) AS balance,
        (SELECT COUNT(*) FROM Device WHERE customerId = c.id AND revokedAt IS NULL) AS deviceCount,
        COALESCE((SELECT SUM(salePrice) FROM Device WHERE customerId = c.id), 0) AS spent,
        (SELECT MAX(activatedOn) FROM Device WHERE customerId = c.id) AS lastBuyDay
    FROM Customer c"""

@Dao
interface CustomerRowDao {
    @Query("$CUSTOMER_ROW ORDER BY c.name COLLATE NOCASE")
    fun observeRows(): Flow<List<CustomerRow>>

    @Query("$CUSTOMER_ROW WHERE c.id = :id")
    fun observeRow(id: Long): Flow<CustomerRow?>

    @Query("$DEVICE_ROW WHERE d.customerId = :id ORDER BY d.activatedOn DESC")
    fun observeDevices(id: Long): Flow<List<DeviceRow>>

    @Query("SELECT * FROM DebtEntry WHERE partyType = 'KH' AND partyId = :id ORDER BY date DESC, id DESC")
    fun observeLedger(id: Long): Flow<List<DebtEntry>>

    @Update
    suspend fun update(customer: Customer)

    @Delete
    suspend fun delete(customer: Customer)

    @Query("SELECT (SELECT COUNT(*) FROM Device WHERE customerId = :id) + (SELECT COUNT(*) FROM DebtEntry WHERE partyType = 'KH' AND partyId = :id) + (SELECT COUNT(*) FROM RepairTicket WHERE customerId = :id)")
    suspend fun linkCount(id: Long): Int
}

private const val TICKET_ROW = """
    SELECT t.*, c.name AS customerName, c.phone AS customerPhone, d.name AS deviceName,
        COALESCE((SELECT SUM(price * qty) FROM RepairItem WHERE ticketId = t.id), 0) AS itemsPrice,
        COALESCE((SELECT SUM(cost * qty) FROM RepairItem WHERE ticketId = t.id), 0) AS itemsCost
    FROM RepairTicket t
    LEFT JOIN Customer c ON c.id = t.customerId
    LEFT JOIN Device d ON d.id = t.deviceId"""

@Dao
interface RepairDao {
    @Query("$TICKET_ROW ORDER BY t.receivedOn DESC, t.id DESC")
    fun observeRows(): Flow<List<TicketRow>>

    @Query("$TICKET_ROW WHERE t.id = :id")
    fun observeRow(id: Long): Flow<TicketRow?>

    @Query("$TICKET_ROW WHERE t.deviceId = :deviceId ORDER BY t.receivedOn DESC")
    fun observeForDevice(deviceId: Long): Flow<List<TicketRow>>

    @Query("$TICKET_ROW WHERE t.customerId = :customerId ORDER BY t.receivedOn DESC")
    fun observeForCustomer(customerId: Long): Flow<List<TicketRow>>

    @Query("SELECT * FROM RepairItem WHERE ticketId = :ticketId ORDER BY id")
    fun observeItems(ticketId: Long): Flow<List<RepairItem>>

    @Query("SELECT COUNT(*) FROM RepairTicket WHERE receivedOn = :day")
    suspend fun countOn(day: Long): Int

    @Query("SELECT * FROM RepairTicket WHERE id = :id")
    suspend fun get(id: Long): RepairTicket?

    @Insert
    suspend fun insertRow(ticket: RepairTicket): Long

    suspend fun insert(ticket: RepairTicket): Long = insertRow(ticket.copy(byUser = ticket.byUser ?: Session.userName))

    @Update
    suspend fun update(ticket: RepairTicket)

    @Insert
    suspend fun insertItem(item: RepairItem): Long

    @Delete
    suspend fun deleteItem(item: RepairItem)
}

@Dao
interface StatsDao {
    @Query("SELECT COALESCE(SUM(amount), 0) FROM DebtEntry WHERE partyType = 'KH'")
    fun observeReceivable(): Flow<Long>
}

// ---------- v2 ----------

@Dao
interface CashDao {
    @Insert
    suspend fun insertRow(entry: CashEntry): Long

    suspend fun insert(entry: CashEntry): Long = insertRow(entry.copy(byUser = entry.byUser ?: Session.userName))

    @Query("SELECT * FROM CashEntry WHERE day = :day ORDER BY at DESC")
    fun observeDay(day: Long): Flow<List<CashEntry>>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM CashEntry WHERE orderId = :orderId AND kind = 'Bán hàng'")
    fun observePaidForOrder(orderId: Long): Flow<Long>

    @Query("SELECT MIN(day) FROM CashEntry")
    fun observeFirstDay(): Flow<Long?>

    @Upsert
    suspend fun upsertClose(close: DayClose)

    suspend fun close(close: DayClose) = upsertClose(close.copy(byUser = close.byUser ?: Session.userName))

    @Query("SELECT * FROM DayClose WHERE day = :day")
    fun observeClose(day: Long): Flow<DayClose?>
}

private const val PART_ROW = """
    SELECT p.*, COALESCE((SELECT SUM(qty) FROM StockMove WHERE partId = p.id), 0) AS stock
    FROM Part p"""

@Dao
interface PartDao {
    @Query("$PART_ROW ORDER BY p.kind, p.name COLLATE NOCASE")
    fun observeRows(): Flow<List<PartRow>>

    @Query("$PART_ROW WHERE p.id = :id")
    suspend fun row(id: Long): PartRow?

    @Query("SELECT * FROM Part WHERE code != '' AND code = :code LIMIT 1")
    suspend fun byCode(code: String): Part?

    @Upsert
    suspend fun upsert(part: Part): Long

    @Delete
    suspend fun delete(part: Part)

    @Insert
    suspend fun insertMove(move: StockMove): Long

    @Query("SELECT (SELECT COUNT(*) FROM StockMove WHERE partId = :id) + (SELECT COUNT(*) FROM SaleLine WHERE partId = :id)")
    suspend fun linkCount(id: Long): Int
}

@Dao
interface OrderDao {
    @Insert
    suspend fun insertRow(order: SaleOrder): Long

    suspend fun insert(order: SaleOrder): Long = insertRow(order.copy(byUser = order.byUser ?: Session.userName))

    @Insert
    suspend fun insertLines(lines: List<SaleLine>)

    @Query("SELECT COUNT(*) FROM SaleOrder WHERE day = :day")
    suspend fun countOn(day: Long): Int

    @Query("SELECT l.*, o.day AS orderDay, o.discount AS discount FROM SaleLine l JOIN SaleOrder o ON o.id = l.orderId")
    fun observeLines(): Flow<List<LineRow>>

    @Query("SELECT * FROM SaleOrder WHERE id = :id")
    fun observe(id: Long): Flow<SaleOrder?>

    @Query("SELECT * FROM SaleLine WHERE orderId = :id ORDER BY id")
    fun observeLinesOf(id: Long): Flow<List<SaleLine>>

    @Query("SELECT * FROM SaleOrder WHERE customerId = :customerId ORDER BY createdAt DESC")
    fun observeForCustomer(customerId: Long): Flow<List<SaleOrder>>
}

private const val INSTALLMENT_ROW = """
    SELECT i.*, c.name AS customerName, c.phone AS customerPhone, o.code AS orderCode,
        (SELECT description FROM SaleLine WHERE orderId = i.orderId AND kind = 'DEVICE' ORDER BY id LIMIT 1) AS deviceName
    FROM Installment i
    LEFT JOIN Customer c ON c.id = i.customerId
    LEFT JOIN SaleOrder o ON o.id = i.orderId"""

@Dao
interface InstallmentDao {
    @Insert
    suspend fun insertAll(items: List<Installment>)

    @Update
    suspend fun update(item: Installment)

    @Query("$INSTALLMENT_ROW ORDER BY i.dueOn, i.seq")
    fun observeRows(): Flow<List<InstallmentRow>>

    @Query("$INSTALLMENT_ROW WHERE i.customerId = :customerId ORDER BY i.dueOn, i.seq")
    fun observeForCustomer(customerId: Long): Flow<List<InstallmentRow>>

    @Query("$INSTALLMENT_ROW WHERE i.orderId = :orderId ORDER BY i.seq")
    fun observeForOrder(orderId: Long): Flow<List<InstallmentRow>>

    @Query("SELECT * FROM Installment WHERE orderId = :orderId AND paid < amount ORDER BY seq")
    suspend fun openForOrder(orderId: Long): List<Installment>

    @Query("SELECT * FROM Installment WHERE customerId = :customerId AND paid < amount ORDER BY dueOn, seq")
    suspend fun openForCustomer(customerId: Long): List<Installment>
}

private const val DEPOSIT_ROW = """
    SELECT dp.*, c.name AS customerName, c.phone AS customerPhone, d.name AS deviceName, d.serial AS serial
    FROM Deposit dp
    LEFT JOIN Customer c ON c.id = dp.customerId
    LEFT JOIN Device d ON d.id = dp.deviceId"""

@Dao
interface DepositDao {
    @Insert
    suspend fun insertRow(deposit: Deposit): Long

    suspend fun insert(deposit: Deposit): Long = insertRow(deposit.copy(byUser = deposit.byUser ?: Session.userName))

    @Update
    suspend fun update(deposit: Deposit)

    @Query("$DEPOSIT_ROW ORDER BY dp.status = 'HOLDING' DESC, dp.holdUntil")
    fun observeRows(): Flow<List<DepositRow>>

    @Query("$DEPOSIT_ROW WHERE dp.deviceId = :deviceId AND dp.status = 'HOLDING' LIMIT 1")
    fun observeHolding(deviceId: Long): Flow<DepositRow?>

    @Query("SELECT * FROM Deposit WHERE deviceId = :deviceId AND status = 'HOLDING' LIMIT 1")
    suspend fun holding(deviceId: Long): Deposit?

    @Query("SELECT deviceId FROM Deposit WHERE status = 'HOLDING'")
    fun observeHeldDeviceIds(): Flow<List<Long>>
}

@Dao
interface SyncDao {
    @Query("SELECT COUNT(*) FROM SyncChange")
    fun observePending(): Flow<Int>

    @Query("SELECT * FROM SyncConflict ORDER BY at DESC")
    fun observeConflicts(): Flow<List<SyncConflict>>

    @Query("DELETE FROM SyncConflict WHERE id = :id")
    suspend fun dismissConflict(id: Long)

    @Query("DELETE FROM SyncChange")
    suspend fun clearOutbox()

    /** Anything a shop would miss if this phone's data were replaced by the shop's. */
    @Query("SELECT (SELECT COUNT(*) FROM Device) + (SELECT COUNT(*) FROM Customer) + (SELECT COUNT(*) FROM SaleOrder) + (SELECT COUNT(*) FROM RepairTicket)")
    suspend fun dataCount(): Int
}

@Dao
interface UserDao {
    @Query("SELECT * FROM AppUser ORDER BY role, name")
    fun observeAll(): Flow<List<AppUser>>

    @Query("SELECT * FROM AppUser WHERE active = 1")
    suspend fun active(): List<AppUser>

    @Query("SELECT * FROM AppUser WHERE id = :id")
    suspend fun get(id: Long): AppUser?

    @Upsert
    suspend fun upsert(user: AppUser)
}
