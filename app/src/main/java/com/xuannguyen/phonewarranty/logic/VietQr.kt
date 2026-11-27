package com.xuannguyen.phonewarranty.logic

import java.text.Normalizer

/** Short name to NAPAS bank BIN, the code VietQR uses to route a transfer. */
// shortcut: common banks only, add a row when a shop uses another one.
val BANKS = listOf(
    "Vietcombank" to "970436", "VietinBank" to "970415", "BIDV" to "970418", "Agribank" to "970405",
    "Techcombank" to "970407", "MB Bank" to "970422", "ACB" to "970416", "VPBank" to "970432",
    "TPBank" to "970423", "Sacombank" to "970403", "VIB" to "970441", "SHB" to "970443",
    "HDBank" to "970437", "OCB" to "970448", "MSB" to "970426", "SeABank" to "970440",
    "Eximbank" to "970431", "LPBank" to "970449", "Nam A Bank" to "970428", "Bac A Bank" to "970409",
    "ABBANK" to "970425", "VietABank" to "970427", "Kienlongbank" to "970452", "PVcomBank" to "970412",
    "BVBank" to "970454", "NCB" to "970419", "Saigonbank" to "970400", "PGBank" to "970430",
    "VietBank" to "970433", "BaoViet Bank" to "970438", "Shinhan Bank" to "970424",
)

fun bankName(bin: String) = BANKS.firstOrNull { it.second == bin }?.first.orEmpty()

/** Bank apps reject or mangle accents in the transfer note: "Cọc Trần Mai" -> "Coc Tran Mai", at most 25 chars. */
fun transferNote(text: String) = Normalizer.normalize(text.replace('đ', 'd').replace('Đ', 'D'), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "").filter { it.isLetterOrDigit() && it.code < 128 || it == ' ' }
    .replace(Regex(" +"), " ").trim().take(25).trim()

private fun tlv(id: String, value: String) = id + value.length.toString().padStart(2, '0') + value

/** CRC-16/CCITT-FALSE, the EMVCo QR checksum. */
fun crc16(text: String): Int {
    var crc = 0xFFFF
    for (b in text.toByteArray()) {
        crc = crc xor ((b.toInt() and 0xFF) shl 8)
        repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
    }
    return crc and 0xFFFF
}

/** EMVCo payload any Vietnamese bank app reads as "transfer [amount] to [account] with [note]". Built offline, no API. */
fun vietQr(bin: String, account: String, amount: Long, note: String): String {
    val merchant = tlv("00", "A000000727") + tlv("01", tlv("00", bin) + tlv("01", account)) + tlv("02", "QRIBFTTA")
    val body = tlv("00", "01") + tlv("01", if (amount > 0) "12" else "11") + tlv("38", merchant) + tlv("53", "704") +
        (if (amount > 0) tlv("54", amount.toString()) else "") + tlv("58", "VN") +
        transferNote(note).let { if (it.isEmpty()) "" else tlv("62", tlv("08", it)) } + "6304"
    return body + crc16(body).toString(16).uppercase().padStart(4, '0')
}
