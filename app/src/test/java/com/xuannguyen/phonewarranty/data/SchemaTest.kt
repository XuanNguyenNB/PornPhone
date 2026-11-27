package com.xuannguyen.phonewarranty.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/**
 * Guards the exported schema of shipped versions. If an entity changes while VERSION is unchanged, Room
 * silently re-exports the old version's JSON and the auto-migration then skips the new columns — which
 * crashes on phones that still hold the old database. That happened once with v1; this keeps it from recurring.
 */
class SchemaTest {
    private val dir = File("schemas/com.xuannguyen.phonewarranty.data.AppDatabase")

    @Test fun v1SchemaIsTheShippedOne() {
        val v1 = dir.resolve("1.json").readText()
        assertEquals("ea0c6a1e922aac7acb5ca15194f8c9ec", Regex("\"identityHash\": \"(\\w+)\"").find(v1)!!.groupValues[1])
        assertFalse("v1 Device must not have v2 columns", v1.contains("\"columnName\": \"source\""))
        assertFalse("v1 Part must not have v2 columns", v1.contains("\"columnName\": \"kind\""))
    }

    /** v2 shipped in 0.7.0 (the APK went out); its schema file must stay exactly as built. */
    @Test fun v2SchemaIsTheShippedOne() {
        val v2 = dir.resolve("2.json").readText()
        assertEquals("58bad6057633271431ee0f551b7ae305", Regex("\"identityHash\": \"(\\w+)\"").find(v2)!!.groupValues[1])
    }

    @Test fun currentVersionHasSchema() = assert(dir.resolve("${AppDatabase.VERSION}.json").exists())
}
