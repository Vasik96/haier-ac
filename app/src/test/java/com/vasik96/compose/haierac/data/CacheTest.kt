package com.vasik96.compose.haierac.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CacheTest {
    private val appliance = Appliance(
        macAddress = "aa-bb-cc-dd-ee-ff",
        typeId = Appliance.TYPE_AC,
        typeName = "AC",
        nickName = "Living room",
        modelName = "AS25",
        brand = "haier",
        code = "123",
        modelId = "456",
        eepromId = "789",
        fwVersion = "5.15.0",
        series = "s",
        serialNumber = "SN",
        topics = listOf("a/b", "c/d"),
    )

    @Test
    fun applianceSurvivesTheCache() {
        assertEquals(appliance, Appliance.fromJson(appliance.toJson()))
        val minimal = appliance.copy(nickName = null, code = null, series = null, topics = emptyList())
        assertEquals(minimal, Appliance.fromJson(minimal.toJson()))
    }

    @Test
    fun commandsKeyFollowsFirmware() {
        assertEquals(appliance.commandsKey, appliance.copy(nickName = "Other").commandsKey)
        assertNotEquals(appliance.commandsKey, appliance.copy(fwVersion = "5.16.0").commandsKey)
    }
}
