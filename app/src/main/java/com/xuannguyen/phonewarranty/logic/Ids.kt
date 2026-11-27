package com.xuannguyen.phonewarranty.logic

import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong

private val random = SecureRandom()
private val last = AtomicLong()

/**
 * Row id that two phones of one shop won't both pick: epoch millis in the high bits, 20 random bits below.
 * Never repeats within this process, even for thousands of rows in one millisecond (CSV import).
 */
fun newId(): Long {
    val candidate = (System.currentTimeMillis() shl 20) or random.nextInt(1 shl 20).toLong()
    return last.updateAndGet { maxOf(it + 1, candidate) }
}
