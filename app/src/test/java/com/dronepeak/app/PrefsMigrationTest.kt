package com.dronepeak.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsMigrationTest {
    private fun oldFile(vararg pairs: Pair<String, Any?>): Map<String, Any?> = mapOf(*pairs)

    @Test fun copiesMovedKeysAbsentFromNewFile() {
        val old = oldFile(
            "auto_fcc" to true,
            "keepalive_running" to false,
            "manual_aircraft_sn" to "1581AB123",
            "aircraft_serial" to "1581CD456",
            "last_update_check" to 1_700_000_000_000L,
        )
        val toCopy = PrefsMigration.entriesToCopy(old, newKeys = emptySet())
        assertEquals(5, toCopy.size)
        assertEquals("auto_fcc" to true, toCopy[0])
        assertEquals("keepalive_running" to false, toCopy[1])
        assertEquals("manual_aircraft_sn" to "1581AB123", toCopy[2])
        assertEquals("aircraft_serial" to "1581CD456", toCopy[3])
        assertEquals("last_update_check" to 1_700_000_000_000L, toCopy[4])
    }

    @Test fun valuesKeepTheirTypes() {
        val toCopy = PrefsMigration.entriesToCopy(
            oldFile("auto_fcc" to true, "aircraft_serial" to "S1", "last_update_check" to 42L),
            newKeys = emptySet(),
        )
        val byKey = toCopy.toMap()
        assertTrue(byKey["auto_fcc"] is Boolean)
        assertTrue(byKey["aircraft_serial"] is String)
        assertTrue(byKey["last_update_check"] is Long)
    }

    @Test fun keyAlreadyInNewFileWinsOverOldValue() {
        // A value the new version already wrote must not be resurrected over.
        val old = oldFile("auto_fcc" to true, "aircraft_serial" to "OLD")
        val toCopy = PrefsMigration.entriesToCopy(old, newKeys = setOf("auto_fcc"))
        assertEquals(listOf("aircraft_serial" to "OLD"), toCopy)
    }

    @Test fun missingOrNullOldKeysAreSkipped() {
        val old = oldFile("manual_aircraft_sn" to null, "aircraft_serial" to "S1")
        val toCopy = PrefsMigration.entriesToCopy(old, newKeys = emptySet())
        assertEquals(listOf("aircraft_serial" to "S1"), toCopy)
    }

    @Test fun dronePeakOwnedKeysAreNeverMigrated() {
        // language and drone_model stay in "dronepeak"; activation lives in a
        // separate file and must not appear here either.
        val old = oldFile(
            "language" to "tr",
            "drone_model" to "mini_5",
            "activated" to true,
            "savedVersion" to 44,
            "update_apk_path" to "/cache/old.apk",
            "auto_fcc" to true,
        )
        val toCopy = PrefsMigration.entriesToCopy(old, newKeys = emptySet())
        assertEquals(listOf("auto_fcc" to true), toCopy)
    }

    @Test fun emptyOldFileCopiesNothing() {
        assertTrue(PrefsMigration.entriesToCopy(emptyMap(), newKeys = emptySet()).isEmpty())
    }

    @Test fun emptyStringValueIsStillCopied() {
        // A cleared manual serial was stored as "" pre-v1.6.3; copying it is
        // the same as the new default, but keeps the migration deterministic.
        val toCopy = PrefsMigration.entriesToCopy(oldFile("manual_aircraft_sn" to ""), newKeys = emptySet())
        assertEquals(listOf("manual_aircraft_sn" to ""), toCopy)
    }
}
