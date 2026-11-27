package com.xuannguyen.phonewarranty.logic

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

const val PIN_LENGTH = 6
const val MAX_WRONG_PINS = 3

fun newSalt(): String = ByteArray(16).also(SecureRandom()::nextBytes).let(Base64.getEncoder()::encodeToString)

/** PBKDF2 so the stored hash can't be brute-forced instantly if someone copies the prefs file. */
fun hashPin(pin: String, salt: String): String {
    val spec = PBEKeySpec(pin.toCharArray(), Base64.getDecoder().decode(salt), 120_000, 256)
    return Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
}

fun pinMatches(pin: String, salt: String, hash: String): Boolean =
    MessageDigest.isEqual(hashPin(pin, salt).toByteArray(), hash.toByteArray())
