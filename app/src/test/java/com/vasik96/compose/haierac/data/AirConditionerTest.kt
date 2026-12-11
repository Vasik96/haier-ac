package com.vasik96.compose.haierac.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uses real captures from https://github.com/Andre0512/hon-test-data (see test resources). */
class AirConditionerTest {

    private fun resource(name: String): JsonObject =
        Json.parseToJsonElement(javaClass.getResource("/hon/$name")!!.readText()).jsonObject

    private val commands311 = HonCommandSet.parse(resource("ac_311_commands.json"))
    private val state311 = parseShadow(resource("ac_311_attributes.json"))
    private val ac311 = AirConditioner(commands311)

    private val commands555 = HonCommandSet.parse(resource("ac_555_commands.json"))
    private val ac555 = AirConditioner(commands555)

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.content

    @Test
    fun parsesCommandSet() {
        val settings = commands311.settings
        assertNotNull(settings)
        settings!!
        assertNull(settings.programKey)
        val temp = settings.parameters["tempSel"] as RangeParameter
        assertEquals(16.0, temp.min, 0.0)
        assertEquals(30.0, temp.max, 0.0)
        assertEquals(1.0, temp.step, 0.0)
        assertNotNull(commands311.stop)
        assertTrue(
            commands311.startPrograms.containsAll(
                setOf("iot_simple_start", "iot_heat", "iot_cool", "iot_dry", "iot_auto", "iot_fan", "iot_self_clean")
            )
        )
        assertEquals("PROGRAMS.AC.IOT_COOL", commands311.startProgram("iot_cool")!!.programKey)
    }

    @Test
    fun detectsCapabilities() {
        assertEquals(AcMode.entries, ac311.modes)
        assertEquals(listOf(FanSpeed.AUTO, FanSpeed.LOW, FanSpeed.MEDIUM, FanSpeed.HIGH), ac311.fanSpeeds)
        assertEquals(
            listOf(AcFeature.TURBO, AcFeature.QUIET, AcFeature.SLEEP, AcFeature.UV, AcFeature.FROST_GUARD, AcFeature.DISPLAY),
            ac311.features,
        )
        assertEquals(listOf(AirflowAxis.VERTICAL, AirflowAxis.HORIZONTAL), ac311.airflowAxes)
        assertEquals(listOf("2", "4", "5", "6", "7"), ac311.airflowPositions[AirflowAxis.VERTICAL])
        assertEquals(listOf("0", "3", "4", "5", "6"), ac311.airflowPositions[AirflowAxis.HORIZONTAL])
        assertEquals(listOf(EcoPilot.OFF, EcoPilot.AVOID, EcoPilot.FOLLOW), ac311.ecoPilotOptions)
        assertEquals(listOf(SelfClean.STANDARD, SelfClean.STERI_56), ac311.selfCleanPrograms)
        assertTrue(ac311.settingsTurnOn)
        assertTrue(ac311.canPowerOff)

        // This model has healthMode and windDirectionHorizontal fixed.
        assertFalse(AcFeature.UV in ac555.features)
        // ... and humanSensingStatus fixed: no Eco Pilot.
        assertEquals(listOf(AirflowAxis.VERTICAL), ac555.airflowAxes)
        assertTrue(ac555.ecoPilotOptions.isEmpty())
    }

    @Test
    fun readsStatus() {
        val status = ac311.status(state311)
        assertFalse(status.power)
        assertEquals(AcMode.COOL, status.mode)
        assertEquals(21.0, status.targetTemperature!!, 0.0)
        assertEquals(23.0, status.indoorTemperature!!, 0.0)
        assertEquals(1.0, status.outdoorTemperature!!, 0.0)
        assertNull(status.indoorHumidity) // reported as 0
        assertEquals(FanSpeed.LOW, status.fanSpeed)
        assertEquals(Airflow(swing = true, position = null), status.airflow[AirflowAxis.VERTICAL])
        // windDirectionHorizontal 4 is the third fixed position (0, 3, 4, 5, 6).
        assertEquals(Airflow(swing = false, position = 3), status.airflow[AirflowAxis.HORIZONTAL])
        assertEquals(EcoPilot.OFF, status.ecoPilot)
        assertNull(status.selfCleaning)
        assertEquals(false, status.features[AcFeature.TURBO])
        assertEquals(true, status.features[AcFeature.DISPLAY])
    }

    @Test
    fun temperatureKeepsOtherSettings() {
        val plan = ac311.temperaturePlan(24.4)!!
        assertEquals("settings", plan.command.name)
        val params = plan.command.buildParameters(state311, plan.overrides)
        assertEquals("24", params.str("tempSel"))
        assertEquals("1", params.str("machMode"))
        assertEquals("3", params.str("windSpeed"))
        assertEquals("8", params.str("windDirectionVertical"))
        assertEquals("4", params.str("windDirectionHorizontal"))
        assertEquals("grSetDAC", params.str("operationName"))
        assertEquals("1", params.str("onOffStatus")) // fixed in settings
        // Every value is sent as a string, like pyhOn.
        assertTrue(params.values.all { (it as JsonPrimitive).isString })
    }

    @Test
    fun modeUsesProgram() {
        val plan = ac311.modePlan(AcMode.HEAT)!!
        assertEquals("startProgram", plan.command.name)
        assertEquals("PROGRAMS.AC.IOT_HEAT", plan.command.programKey)
        val params = plan.command.buildParameters(state311, plan.overrides)
        assertEquals("4", params.str("machMode"))
        assertEquals("1", params.str("onOffStatus"))
        assertEquals("21", params.str("tempSel"))
    }

    @Test
    fun coolProgramCoercesUnsupportedState() {
        // IOT_COOL does not allow vertical position 7: fall back to the default instead of failing.
        val plan = ac311.modePlan(AcMode.COOL)!!
        val params = plan.command.buildParameters(state311 + ("windDirectionVertical" to "7"), plan.overrides)
        assertEquals("5", params.str("windDirectionVertical"))
    }

    @Test
    fun ancillaryParametersMatchPyhOn() {
        val ancillary = commands311.startProgram("iot_cool")!!.buildAncillaryParameters()
        assertEquals("[standard]", ancillary.str("programFamily"))
        assertEquals("0", ancillary.str("ecoMode"))
        assertEquals("1", ancillary.str("remoteVisible"))
        assertFalse("programRules" in ancillary)
    }

    @Test
    fun powerPlans() {
        val off = ac311.powerOffPlan()!!
        assertEquals("stopProgram", off.command.name)
        assertEquals("0", off.command.buildParameters(state311, off.overrides).str("onOffStatus"))

        val on = ac311.powerOnPlan(state311)!!
        assertEquals("iot_simple_start", on.command.programName)
        val params = on.command.buildParameters(state311, on.overrides)
        assertEquals("1", params.str("onOffStatus"))
        assertEquals("1", params.str("machMode")) // keeps the current mode
    }

    @Test
    fun featureAndAirflowPlans() {
        val turbo = ac311.featurePlan(AcFeature.TURBO, true)!!
        val turboParams = turbo.command.buildParameters(
            state311 + mapOf("muteStatus" to "1", "silentSleepStatus" to "1"),
            turbo.overrides,
        )
        assertEquals("1", turboParams.str("rapidMode"))
        // Rapid mode turns the silent and night modes off, like the hOn app.
        assertEquals("0", turboParams.str("muteStatus"))
        assertEquals("0", turboParams.str("silentSleepStatus"))
        val quiet = ac311.featurePlan(AcFeature.QUIET, true)!!
        assertEquals(mapOf("muteStatus" to "1", "rapidMode" to "0"), quiet.overrides)
        assertEquals(mapOf("rapidMode" to "0"), ac311.featurePlan(AcFeature.TURBO, false)!!.overrides)

        val vFixed = ac311.airflowPlan(AirflowAxis.VERTICAL, 3)!!
        assertEquals("5", vFixed.command.buildParameters(state311, vFixed.overrides).str("windDirectionVertical"))
        val hSwing = ac311.airflowPlan(AirflowAxis.HORIZONTAL, null)!!
        assertEquals("7", hSwing.command.buildParameters(state311, hSwing.overrides).str("windDirectionHorizontal"))
        assertEquals("6", ac311.airflowPlan(AirflowAxis.HORIZONTAL, 5)!!.overrides["windDirectionHorizontal"])
        assertNull(ac311.airflowPlan(AirflowAxis.HORIZONTAL, 6))
        assertNull(ac555.airflowPlan(AirflowAxis.HORIZONTAL, null))

        val avoid = ac311.ecoPilotPlan(EcoPilot.AVOID)!!
        assertEquals("1", avoid.command.buildParameters(state311, avoid.overrides).str("humanSensingStatus"))
        assertNull(ac555.ecoPilotPlan(EcoPilot.FOLLOW))

        val clean = ac311.selfCleanPlan(SelfClean.STANDARD)!!
        assertEquals("PROGRAMS.AC.IOT_SELF_CLEAN", clean.command.programKey)
        val cleanParams = clean.command.buildParameters(state311, clean.overrides)
        assertEquals("1", cleanParams.str("selfCleaningStatus"))
        assertEquals("1", cleanParams.str("onOffStatus"))

        val fan = ac311.fanPlan(FanSpeed.AUTO)!!
        assertEquals("5", fan.command.buildParameters(state311, fan.overrides).str("windSpeed"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidOverride() {
        commands311.settings!!.buildParameters(state311, mapOf("tempSel" to "35"))
    }

    @Test
    fun rangeParameter() {
        val half = RangeParameter("t", min = 16.0, max = 30.0, step = 0.5, default = 22.0)
        assertEquals("22.5", half.accept("22.5"))
        assertEquals("22.5", half.accept("22,5"))
        assertNull(half.accept("22.3"))
        assertEquals(22.5, half.snap(22.3), 0.0)
        assertEquals(30.0, half.snap(40.0), 0.0)
        assertEquals("21", half.coerce("21.00"))
        assertEquals(JsonPrimitive("22.5"), half.toJson("22.5"))
        assertFalse(half.isWholeNumbers)
    }

    @Test
    fun enumAcceptsNumericForms() {
        val p = commands311.settings!!.parameters["machMode"] as EnumParameter
        assertEquals(listOf("0", "1", "2", "4", "6"), p.values)
        assertEquals("4", p.accept("4.0"))
        assertNull(p.accept("3"))
    }

    @Test
    fun shadowParsing() {
        assertEquals("21.00", state311["tempSel"])
        assertEquals("0", state311["onOffStatus"])
        assertEquals("1", resource("ac_555_attributes.json").jsonObject["shadow"]!!.jsonObject["parameters"]!!
            .jsonObject["onOffStatus"]!!.jsonObject["parNewVal"]!!.jsonPrimitive.content)
    }
}
