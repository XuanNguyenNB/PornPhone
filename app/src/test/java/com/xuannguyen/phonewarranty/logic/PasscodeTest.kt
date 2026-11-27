package com.xuannguyen.phonewarranty.logic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasscodeTest {
    @Test fun matchesOnlyTheRightPin() {
        val salt = newSalt()
        val hash = hashPin("123456", salt)
        assertTrue(pinMatches("123456", salt, hash))
        assertFalse(pinMatches("123457", salt, hash))
    }

    @Test fun saltChangesHash() = assertNotEquals(hashPin("123456", newSalt()), hashPin("123456", newSalt()))
}
