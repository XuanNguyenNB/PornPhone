package com.xuannguyen.phonewarranty.logic

import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** RFC 4180 reader: quoted fields, doubled quotes, newlines inside quotes. Delimiter guessed from the header. */
fun parseCsv(text: String): List<List<String>> {
    val src = text.removePrefix("\uFEFF")
    val header = src.lineSequence().firstOrNull().orEmpty()
    val delimiter = listOf(',', ';', '\t').maxBy { d -> header.count { it == d } }
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var i = 0
    while (i < src.length) {
        val ch = src[i]
        when {
            quoted && ch == '"' && src.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
            ch == '"' && (quoted || field.isEmpty()) -> quoted = !quoted
            !quoted && ch == delimiter -> { row += field.toString(); field.clear() }
            !quoted && (ch == '\n' || ch == '\r') -> {
                if (ch == '\r' && src.getOrNull(i + 1) == '\n') i++
                row += field.toString(); field.clear()
                if (row.any(String::isNotBlank)) rows += row
                row = mutableListOf()
            }
            else -> field.append(ch)
        }
        i++
    }
    row += field.toString()
    if (row.any(String::isNotBlank)) rows += row
    return rows
}

fun csvLine(fields: List<String>): String = fields.joinToString(",") { f ->
    if (f.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + f.replace("\"", "\"\"") + "\"" else f
}

/** "Giá nhập (VNĐ)" -> "gianhapvnd": no accents, no spaces, so any spelling of a header matches. */
fun headerKey(h: String): String =
    Normalizer.normalize(h.lowercase().replace('đ', 'd'), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").filter(Char::isLetterOrDigit)

/** Column meanings, most specific first: IMEI2 must claim "imei2" before SERIAL's "imei" can. */
enum class CsvField(val label: String, vararg val aliases: String) {
    IMEI2("IMEI 2", "imei2", "imeiphu"),
    SERIAL("Serial/IMEI", "serialimei", "imeiserial", "maserial", "soserial", "serial", "imei1", "imei", "maimei", "ma"),
    NAME("Tên máy", "tenmay", "tensanpham", "sanpham", "tenthietbi", "thietbi", "model", "ten", "name", "product"),
    IMPORT("Giá nhập", "gianhap", "giavon", "von", "cost"),
    SALE("Giá bán", "giaban", "giabanle", "price"),
    DAYS("Bảo hành (ngày)", "baohanh", "thoihanbaohanh", "thoihan", "songaybaohanh", "warranty"),
    CREATED("Ngày tạo", "ngaytao", "ngaynhap", "created"),
    SOLD("Ngày bán", "ngayban", "ngaykichhoat", "kichhoat", "activated"),
    CUSTOMER("Khách hàng", "khachhang", "tenkhach", "khach", "customer"),
    PHONE("SĐT", "sodienthoai", "dienthoai", "sdt", "phone"),
    NOTE("Ghi chú", "ghichu", "note"),
}

fun mapHeader(header: List<String>): Map<CsvField, Int> {
    val keys = header.map(::headerKey)
    val taken = mutableSetOf<Int>()
    val result = mutableMapOf<CsvField, Int>()
    // Exact names first, then "contains" (e.g. "giaban vnd"), so "Giá bán" never lands on a generic alias.
    for (exact in listOf(true, false)) for (field in CsvField.entries) {
        if (field in result) continue
        val col = keys.indices.firstOrNull { i ->
            i !in taken && field.aliases.any { a -> if (exact) keys[i] == a else a.length >= 4 && keys[i].contains(a) }
        } ?: continue
        result[field] = col; taken += col
    }
    return result
}

data class CsvDevice(
    val line: Int, val serial: String, val imei2: String, val name: String,
    val importPrice: Long, val salePrice: Long, val warrantyDays: Int,
    val createdOn: LocalDate?, val soldOn: LocalDate?, val customer: String, val phone: String, val note: String,
)

data class CsvImport(val devices: List<CsvDevice>, val errors: List<String>, val columns: Map<CsvField, Int>)

private val dateFormats = listOf("d/M/yyyy", "d-M-yyyy", "d.M.yyyy", "yyyy-M-d", "yyyy/M/d").map { DateTimeFormatter.ofPattern(it) }

/** Accepts 21/10/2026, 2026-10-21 and the same followed by a time ("21/10/2026 14:30"). */
fun parseDay(text: String): LocalDate? {
    val t = text.trim().substringBefore(' ').substringBefore('T')
    if (t.isEmpty()) return null
    return dateFormats.firstNotNullOfOrNull { runCatching { LocalDate.parse(t, it) }.getOrNull() }
}

/** "180", "180 ngày", "6 tháng", "1 năm" -> days. */
fun parseDays(text: String): Int? {
    val n = text.filter(Char::isDigit).toIntOrNull() ?: return null
    val k = headerKey(text)
    return when { "thang" in k -> n * 30; "nam" in k -> n * 365; else -> n }
}

fun readDevicesCsv(text: String, defaultDays: Int = 180): CsvImport {
    val rows = parseCsv(text)
    if (rows.isEmpty()) return CsvImport(emptyList(), listOf("File trống"), emptyMap())
    val cols = mapHeader(rows.first())
    if (CsvField.SERIAL !in cols) return CsvImport(emptyList(), listOf("Không thấy cột Serial/IMEI. Dòng đầu file phải là tên cột."), cols)
    val devices = mutableListOf<CsvDevice>()
    val errors = mutableListOf<String>()
    val seen = mutableSetOf<String>()
    rows.drop(1).forEachIndexed { i, r ->
        val line = i + 2
        fun get(f: CsvField) = cols[f]?.let { r.getOrNull(it) }?.trim().orEmpty()
        val serial = get(CsvField.SERIAL)
        val key = codeKey(serial)
        when {
            key.isEmpty() -> errors += "Dòng $line: thiếu serial/IMEI"
            !seen.add(key) -> errors += "Dòng $line: $serial bị trùng trong file"
            else -> devices += CsvDevice(
                line, serial, get(CsvField.IMEI2), get(CsvField.NAME).ifBlank { "Máy không tên" },
                parseMoney(get(CsvField.IMPORT)) ?: 0, parseMoney(get(CsvField.SALE)) ?: 0,
                parseDays(get(CsvField.DAYS)) ?: defaultDays,
                parseDay(get(CsvField.CREATED)), parseDay(get(CsvField.SOLD)),
                get(CsvField.CUSTOMER), get(CsvField.PHONE).filter { it.isDigit() || it == '+' }, get(CsvField.NOTE),
            )
        }
    }
    return CsvImport(devices, errors, cols)
}

val EXPORT_HEADER = listOf("Serial/IMEI", "IMEI 2", "Tên máy", "Giá nhập", "Giá bán", "Bảo hành (ngày)", "Ngày tạo", "Ngày bán", "Khách hàng", "SĐT", "Trạng thái", "Ghi chú")
