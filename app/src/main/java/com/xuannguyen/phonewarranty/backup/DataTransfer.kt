package com.xuannguyen.phonewarranty.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.room3.withWriteTransaction
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.data.AppDatabase
import com.xuannguyen.phonewarranty.data.Customer
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.logic.CsvDevice
import com.xuannguyen.phonewarranty.logic.EXPORT_HEADER
import com.xuannguyen.phonewarranty.logic.codeKey
import com.xuannguyen.phonewarranty.logic.csvLine
import com.xuannguyen.phonewarranty.logic.day
import com.xuannguyen.phonewarranty.logic.millisToDay
import com.xuannguyen.phonewarranty.logic.today
import com.xuannguyen.phonewarranty.logic.warrantyStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset
import java.time.ZoneId

/** Excel opens UTF-8 CSV correctly only with a BOM; Vietnamese turns into garbage otherwise. */
suspend fun exportDevicesCsv(db: AppDatabase, out: File): File = withContext(Dispatchers.IO) {
    val rows = db.devices().observeRows().first()
    val text = buildString {
        append('\uFEFF').append(csvLine(EXPORT_HEADER)).append("\r\n")
        rows.forEach { r ->
            val d = r.device
            val status = warrantyStatus(d.activatedOn, d.warrantyDays, d.revokedAt != null, today()).label
            append(csvLine(listOf(d.serial, d.imei2, d.name, d.importPrice.toString(), d.salePrice.toString(), d.warrantyDays.toString(),
                millisToDay(d.createdAt), d.activatedOn?.let(::day).orEmpty(), r.customerName.orEmpty(), r.customerPhone.orEmpty(), status, d.note))).append("\r\n")
        }
    }
    out.writeText(text)
    out
}

/** UTF-8 first; old Excel "CSV" saves Vietnamese as Windows-1258. */
fun readText(context: Context, uri: Uri): String {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return ""
    val utf8 = bytes.decodeToString()
    return if ('�' in utf8) runCatching { String(bytes, Charset.forName("windows-1258")) }.getOrDefault(utf8) else utf8
}

data class ImportResult(val added: Int, val skipped: Int)

private suspend fun knownKeys(db: AppDatabase, items: List<CsvDevice>) =
    db.devices().findByKeys(items.flatMap { listOf(codeKey(it.serial), codeKey(it.imei2)) }.filter(String::isNotEmpty))
        .flatMap { listOf(it.serialKey, it.imei2Key) }.toSet()

private fun CsvDevice.isKnown(keys: Set<String>) = codeKey(serial) in keys || (imei2.isNotBlank() && codeKey(imei2) in keys)

/** Unsold phones an import would add to stock, for the free plan's cap. */
suspend fun newInStock(db: AppDatabase, items: List<CsvDevice>): Int = knownKeys(db, items).let { keys -> items.count { it.soldOn == null && !it.isKnown(keys) } }

/** Adds devices whose serial/IMEI isn't in stock yet; links or creates customers by phone, then by exact name. */
suspend fun importDevices(db: AppDatabase, items: List<CsvDevice>): ImportResult = db.withWriteTransaction {
    val existing = knownKeys(db, items)
    var added = 0
    for (d in items) {
        if (d.isKnown(existing)) continue
        val customerId = when {
            d.phone.isNotBlank() -> (db.customers().findByPhone(d.phone) ?: db.customers().findByName(d.customer).takeIf { d.customer.isNotBlank() })?.id
                ?: db.customers().insert(Customer(name = d.customer.ifBlank { "Khách ${d.phone}" }, phone = d.phone))
            d.customer.isNotBlank() -> db.customers().findByName(d.customer)?.id ?: db.customers().insert(Customer(name = d.customer))
            else -> null
        }
        db.devices().insert(
            Device(
                serial = d.serial, serialKey = codeKey(d.serial), imei2 = d.imei2, imei2Key = codeKey(d.imei2), name = d.name,
                importPrice = d.importPrice, salePrice = d.salePrice, warrantyDays = d.warrantyDays,
                createdAt = d.createdOn?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: System.currentTimeMillis(),
                activatedOn = d.soldOn?.toEpochDay(), customerId = customerId, note = d.note,
            ),
        )
        added++
    }
    ImportResult(added, items.size - added)
}

/**
 * Restores run in the app scope behind a full-screen "restoring" view (no screen holds the database open),
 * then restart the process so everything reopens on the restored file.
 */
object RestoreGate {
    var active by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)

    fun run(app: App, block: suspend () -> Unit) {
        active = true
        app.appScope.launch {
            try {
                block()
                restart(app)
            } catch (e: BackupException) {
                // Validation failed before anything was replaced: the app can keep going.
                error = e.message
                active = false
            } catch (e: Exception) {
                error = "Khôi phục thất bại: ${e.message}"
                // The database may already be closed; a restart reopens whatever is on disk.
                Handler(Looper.getMainLooper()).postDelayed({ restart(app) }, 2500)
            }
        }
    }

    private fun restart(context: Context) = context.startActivity(
        Intent(context, RestartActivity::class.java).putExtra(RestartActivity.PID, Process.myPid()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
