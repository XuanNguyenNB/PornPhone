package com.xuannguyen.phonewarranty.logic

/**
 * Codes read from a *#06# screen, box label or barcode, already normalized with [codeKey].
 * [imei2Only]: the one IMEI found is labelled IMEI2, so IMEI1 is in view but not read yet.
 */
data class ScanCodes(val imeis: List<String>, val serials: List<String>, val imei2Only: Boolean = false) {
    val keys get() = (imeis + serials).distinct()
    fun isEmpty() = imeis.isEmpty() && serials.isEmpty()

    /** Codes present in both reads; OCR misreads rarely repeat, so this filters them out. */
    infix fun intersect(other: ScanCodes) = ScanCodes(imeis.filter { it in other.imeis }, serials.filter { it in other.serials })
}

fun luhnValid(digits: String): Boolean {
    if (digits.isEmpty() || !digits.all(Char::isDigit)) return false
    val sum = digits.reversed().mapIndexed { i, c ->
        val d = c - '0'
        if (i % 2 == 1) (d * 2).let { if (it > 9) it - 9 else it } else d
    }.sum()
    return sum % 10 == 0
}

/**
 * Batch list text, one device per line as "IMEI1 [IMEI2]". Adds the scanned device, or fills in IMEI2 when the
 * camera caught IMEI1 alone in an earlier frame. Returns null when the scan adds nothing new.
 */
fun appendScanLine(text: String, codes: ScanCodes): String? {
    val scanned = codes.imeis.take(2).ifEmpty { codes.serials.take(1) }
    if (scanned.isEmpty()) return null
    val rows = text.lines().filter(String::isNotBlank).map { it.trim().split(spaces) }.toMutableList()
    val i = rows.indexOfFirst { row -> row.any { codeKey(it) in scanned } }
    if (i < 0) rows += scanned
    else {
        val added = scanned.filter { s -> rows[i].none { codeKey(it) == s } }
        if (added.isEmpty() || rows[i].size >= 2) return null
        rows[i] = (rows[i] + added).take(2)
    }
    return rows.joinToString("\n") { it.joinToString(" ") }
}

private val nonCodeChars = Regex("[^0-9/ ]+")
private val spaces = Regex("\\s+")
// "IMEI1:", "IMEI 2", "IMEI (slot 2)", "SIM 1"; OCR often reads the I of IMEI as l.
private val slotLabel = Regex("(?:IME[IL1]|SLOT|SIM)\\s*\\(?\\s*([12])(?!\\d)", RegexOption.IGNORE_CASE)
private val digitLike = Regex("[0-9OoDIl|SZB]{4,}")
private val lookAlikes = mapOf('O' to '0', 'o' to '0', 'D' to '0', 'I' to '1', 'l' to '1', '|' to '1', 'S' to '5', 'Z' to '2', 'B' to '8')

/** OCR reads look-alike letters into long numbers ("8690980851944l7"); fixed only in runs that are at least 3/4 digits. */
private fun fixDigits(line: String) = digitLike.replace(line) { m ->
    val run = m.value
    if (run.count(Char::isDigit) * 4 < run.length * 3) run else run.map { lookAlikes[it] ?: it }.joinToString("")
}

/**
 * Finds IMEIs and serial numbers in OCR text or barcode values.
 * IMEI: 15 digits passing Luhn, possibly split by spaces or slashes ("35 290611 123456 5", Samsung's "352906/11/123456/5").
 * Ordered IMEI1 first when an "IMEI1"/"IMEI2" label is on the same line or the line above, else in reading order.
 * Serial: mixed letters+digits token of 8..20 chars ("R5XN12206", "70139/R5XN12206").
 */
fun extractCodes(text: String): ScanCodes {
    val imeis = LinkedHashMap<String, Int>() // IMEI -> slot: 0 = labelled IMEI1, 1 = unlabelled, 2 = labelled IMEI2
    val serials = LinkedHashSet<String>()
    var carried = 1
    for (line in text.lines()) {
        val label = slotLabel.find(line)?.let { if (it.groupValues[1] == "1") 0 else 2 }
        val slot = label ?: carried
        var found = false
        // Digit groups inside one segment may belong to one IMEI; letters/colons end a segment ("IMEI1:8660...").
        for (segment in fixDigits(line).split(nonCodeChars)) {
            val groups = segment.split(spaces).map { it.replace("/", "") }.filter { it.isNotEmpty() }
            for (start in groups.indices) {
                var joined = ""
                for (g in groups.drop(start)) {
                    joined += g
                    if (joined.length >= 15) break
                }
                if (joined.length == 15 && luhnValid(joined)) {
                    found = true
                    // A label wins over an unlabelled sighting of the same IMEI (e.g. its barcode).
                    if (slot != 1 || joined !in imeis) imeis[joined] = slot
                }
            }
        }
        carried = if (label != null && !found) label else 1
        for (token in line.split(spaces)) {
            val key = codeKey(token)
            if (key.length in 8..20 && key.any(Char::isLetter) && key.any(Char::isDigit)) serials += key
        }
    }
    return ScanCodes(imeis.entries.sortedBy { it.value }.map { it.key }, serials.toList(), imeis.values.singleOrNull() == 2)
}
