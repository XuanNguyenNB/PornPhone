package com.xuannguyen.phonewarranty.logic

/** Checks done when buying a used phone, in the order a technician goes through them. */
val INSPECTION_ITEMS = listOf(
    "Màn hình", "Cảm ứng", "Face ID / Vân tay", "Camera trước", "Camera sau",
    "Loa / Mic", "Sạc", "Sóng / Wi-Fi / Bluetooth", "Nút bấm",
)

val GRADES = listOf("99%", "98%", "97%", "95%", "Máy lỗi")

/** Stored as "Màn hình=OK;Cảm ứng=LỖI;…" — readable as-is in CSV exports and backups. */
fun encodeInspection(results: Map<String, Boolean>): String =
    INSPECTION_ITEMS.filter { it in results }.joinToString(";") { "$it=${if (results[it] == true) "OK" else "LỖI"}" }

fun decodeInspection(text: String): Map<String, Boolean> =
    text.split(';').mapNotNull { part -> part.split('=').takeIf { it.size == 2 }?.let { (k, v) -> k to (v == "OK") } }.toMap()

/** Starting point for the grade; the shop adjusts it after looking at scratches. */
fun suggestGrade(results: Map<String, Boolean>, battery: Int?): String {
    val fails = results.count { !it.value }
    val pin = battery ?: 100
    return when {
        fails >= 2 -> "Máy lỗi"
        fails == 1 -> "95%"
        pin >= 90 -> "99%"
        pin >= 85 -> "98%"
        pin >= 80 -> "97%"
        else -> "95%"
    }
}
