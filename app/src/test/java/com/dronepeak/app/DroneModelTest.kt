package com.dronepeak.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DroneModelTest {
    @Test fun unknownOrMissingIdFallsBackToGeneric() {
        assertEquals(DroneModel.GENERIC, DroneModel.fromId(null))
        assertEquals(DroneModel.GENERIC, DroneModel.fromId(""))
        assertEquals(DroneModel.GENERIC, DroneModel.fromId("removed_model"))
    }

    @Test fun everyModelRoundTripsThroughItsId() {
        DroneModel.entries.forEach { assertEquals(it, DroneModel.fromId(it.id)) }
    }

    @Test fun idsAreUnique() {
        assertEquals(DroneModel.entries.size, DroneModel.entries.map { it.id }.toSet().size)
        assertTrue(DroneModel.entries.all { it.id.isNotBlank() })
    }
}
