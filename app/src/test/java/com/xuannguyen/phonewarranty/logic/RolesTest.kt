package com.xuannguyen.phonewarranty.logic

import com.xuannguyen.phonewarranty.data.AppUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RolesTest {
    @Test fun legacyDevicePinBecomesOwnerPin() {
        val salt = newSalt()
        val owner = legacyOwner(salt, hashPin("123456", salt))
        assertEquals(owner, userForPin(listOf(owner), "123456"))
        assertTrue(owner.isOwner)
        assertNull(userForPin(listOf(owner), "654321"))
    }

    @Test fun pinFindsThePersonAndInactiveCantUnlock() {
        val lan = newUser(" Lan ", AppUser.STAFF, "111111")
        val tuan = newUser("Tuấn", AppUser.STAFF, "222222").copy(active = false)
        assertEquals("Lan", userForPin(listOf(lan, tuan), "111111")?.name)
        assertNull(userForPin(listOf(lan, tuan), "222222"))
    }

    @Test fun onlyOwnerSeesCost() {
        assertFalse(newUser("Lan", AppUser.STAFF, "111111").canSeeCost)
        assertTrue(newUser("Phúc", AppUser.OWNER, "111111").canSeeCost)
        assertTrue((null as AppUser?).canSeeCost)
    }
}
