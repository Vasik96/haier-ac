package com.vasik96.compose.haierac.data

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Request formats taken from the official hOn app (CronMicroservice, OtaMicroservice). */
class ScheduleAndFirmwareTest {

    private lateinit var server: MockWebServer
    private lateinit var api: HonApi

    private val prague = ZoneId.of("Europe/Prague")
    private val appliance = Appliance("aa-bb-cc", 11, "AC", "Ložnice", null, null, null, null, null, null, null, null)
    private val commands = HonCommandSet.parse(
        Json.parseToJsonElement(javaClass.getResource("/hon/ac_311_commands.json")!!.readText()).jsonObject
    )
    private val ac = AirConditioner(commands)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = HonApi(mobileId = "0123456789abcdef", baseUrl = server.url("/"), cacheUrl = server.url("/cache/"))
    }

    @After
    fun tearDown() = server.close()

    private fun json(body: String) =
        MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(body).build()

    private suspend fun login() {
        server.enqueue(json("""{"session_id":"sess-1"}"""))
        server.enqueue(json("""{"tokens":{"cognito_token":"cog","id_token":"idt","refresh_token":"r"}}"""))
        api.login("user@example.com", "pw")
        server.takeRequest(); server.takeRequest()
    }

    private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.content

    @Test
    fun scheduleBodyMatchesHonApp() {
        // Thursday 2026-12-10 20:00 in Prague (UTC+1).
        val now = ZonedDateTime.of(2026, 12, 10, 20, 0, 0, 0, prague)
        val draft = ScheduleDraft(
            mode = AcMode.COOL,
            temperature = 24.0,
            start = LocalTime.of(7, 0),
            end = LocalTime.of(6, 30),
            frequency = ScheduleFrequency.WEEKLY,
            days = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
        )
        val start = ac.scheduleProgram(AcMode.COOL)!!
        val body = api.scheduleBody(
            appliance, commands, draft,
            start, start.buildParameters(emptyMap(), mapOf("tempSel" to "24", "onOffStatus" to "1")),
            commands.stop, commands.stop!!.buildParameters(emptyMap(), mapOf("onOffStatus" to "0")),
            now,
        )
        assertEquals(-60, body["timezoneOffset"]!!.jsonPrimitive.content.toInt())
        assertEquals("aa-bb-cc", body.str("macAddress"))
        assertEquals("PROGRAMS.AC.IOT_COOL", body.str("scheduledProgram"))
        assertEquals("weekly", body.str("frequency"))
        assertEquals("false", body.str("maintenance"))
        assertEquals("true", body.str("isActive"))
        // Next chosen day after Thursday evening is Friday; the end (06:30) falls on the next day.
        assertEquals("2026-12-11T06:00:00.000Z", body.str("dateISOstart"))
        assertEquals("2026-12-12T05:30:00.000Z", body.str("dateISOend"))
        // Days are 0-based from Monday, like the hOn app.
        assertEquals(JsonArray(listOf(JsonPrimitive(0), JsonPrimitive(4))), body["days"])

        val setupStart = body["setupStart"]!!.jsonObject
        assertEquals("startProgram", setupStart.str("commandName"))
        assertEquals("PROGRAMS.AC.IOT_COOL", setupStart.str("programName"))
        assertEquals("24.00", setupStart["parameters"]!!.jsonObject.str("tempSel"))
        assertEquals("1", setupStart["parameters"]!!.jsonObject.str("onOffStatus"))
        val setupEnd = body["setupEnd"]!!.jsonObject
        assertEquals("stopProgram", setupEnd.str("commandName"))
        assertEquals("0", setupEnd["parameters"]!!.jsonObject.str("onOffStatus"))
    }

    @Test
    fun turnOffOnlySchedule() {
        val now = ZonedDateTime.of(2026, 12, 10, 20, 0, 0, 0, prague)
        val draft = ScheduleDraft(AcMode.COOL, null, null, LocalTime.of(23, 0), ScheduleFrequency.ONCE, emptySet())
        val start = ac.scheduleProgram(AcMode.COOL)!!
        val body = api.scheduleBody(
            appliance, commands, draft, start, JsonObject(emptyMap()),
            commands.stop, commands.stop!!.buildParameters(emptyMap(), mapOf("onOffStatus" to "0")), now,
        )
        assertFalse("setupStart" in body)
        assertFalse("scheduledProgram" in body)
        assertFalse("days" in body)
        assertEquals("once", body.str("frequency"))
        assertEquals("2026-12-10T22:00:00.000Z", body.str("dateISOstart"))
        assertEquals("2026-12-10T22:00:00.000Z", body.str("dateISOend"))
    }

    @Test
    fun parsesSchedules() {
        val payload = Json.parseToJsonElement(
            """
            [{"id":"s1","scheduledProgram":"PROGRAMS.AC.IOT_HEAT","frequency":"weekly","days":[0,2],
              "dateISOstart":"2026-12-11T06:00:00.000Z","dateISOend":"2026-12-11T08:30:00.000Z","isActive":false,
              "maintenance":false,"setupStart":{"parameters":{"tempSel":"22.00"}},"setupEnd":{}},
             {"id":"s2","frequency":"once","dateISOstart":"2026-12-10T22:00:00.000Z","dateISOend":"2026-12-10T22:00:00.000Z",
              "setupEnd":{}},
             {"id":"m1","maintenance":true,"frequency":"monthly"}]
            """
        )
        val list = AcSchedule.parseList(payload, prague)
        assertEquals(3, list.size)
        val heat = list[0]
        assertEquals(AcMode.HEAT, heat.mode)
        assertEquals(LocalTime.of(7, 0), heat.start)
        assertEquals(LocalTime.of(9, 30), heat.end)
        assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), heat.days)
        assertEquals(22.0, heat.temperature!!, 0.0)
        assertFalse(heat.active)
        val off = list[1]
        assertNull(off.start)
        assertEquals(LocalTime.of(23, 0), off.end)
        assertTrue(off.active)
        assertTrue(list[2].maintenance)
        // The real answer is an object (captured from the hOn cloud, empty account).
        val empty = """{"scheduledProgramsMaintenance":[],"scheduledPrograms":[],"scheduleRunningProgramEnd":[]}"""
        assertTrue(AcSchedule.parseList(Json.parseToJsonElement(empty)).isEmpty())
        val wrapped = AcSchedule.parseList(
            Json.parseToJsonElement("""{"scheduledPrograms":[{"id":"x"}],"scheduleRunningProgramEnd":[{"id":"e"}]}""")
        )
        assertEquals(listOf("x" to false, "e" to true), wrapped.map { it.id to it.endsRunningProgram })
    }

    @Test
    fun scheduleRequests() = runTest {
        login()
        server.enqueue(json("""{"payload":[{"id":"s1","frequency":"everyday","dateISOstart":"2026-12-11T06:00:00.000Z","setupStart":{}}]}"""))
        val schedules = api.schedules(appliance)
        assertEquals("/cron/v1/air-conditioner/aa-bb-cc", server.takeRequest().url.encodedPath)
        assertEquals(1, schedules.size)

        server.enqueue(MockResponse.Builder().code(200).body("").build())
        api.setScheduleActive(appliance, schedules[0], false)
        val put = server.takeRequest()
        assertEquals("PUT", put.method)
        assertEquals("/cron/v1/air-conditioner/s1", put.url.encodedPath)
        val putBody = Json.parseToJsonElement(put.body!!.utf8()).jsonObject
        assertEquals(setOf("timezoneOffset", "macAddress", "maintenance", "isActive"), putBody.keys)
        assertEquals("false", putBody.str("isActive"))

        server.enqueue(MockResponse.Builder().code(200).body("").build())
        api.deleteSchedule(appliance, schedules[0])
        val delete = server.takeRequest()
        assertEquals("DELETE", delete.method)
        assertEquals("/cron/v1/air-conditioner/s1", delete.url.encodedPath)
        val deleteBody = Json.parseToJsonElement(delete.body!!.utf8()).jsonObject
        assertEquals("aa-bb-cc", deleteBody.str("macAddress"))
        assertEquals("false", deleteBody.str("maintenance"))
    }

    @Test
    fun firmwareRequests() = runTest {
        login()
        server.enqueue(json("""{"payload":[{"jobId":"job-1","state":"NOTIFIED","targetVersion":"2.1"}]}"""))
        val campaigns = api.firmwareCampaigns(appliance)
        val get = server.takeRequest()
        assertEquals("/cache/ota/v1/active-campaigns", get.url.encodedPath)
        assertEquals("aa-bb-cc", get.url.queryParameter("macAddress"))
        assertEquals(listOf(OtaCampaign("job-1", "NOTIFIED", "2.1")), campaigns)
        assertEquals(OtaStatus.AVAILABLE, campaigns[0].status)

        server.enqueue(MockResponse.Builder().code(200).body("").build())
        api.updateFirmware(appliance, campaigns[0])
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("/ota/v1/update-ota-firmware", post.url.encodedPath)
        val body = Json.parseToJsonElement(post.body!!.utf8()).jsonObject
        assertEquals("job-1", body.str("jobId"))
        assertEquals(listOf("aa-bb-cc"), body["macAddresses"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun otaStates() {
        assertEquals(OtaStatus.IN_PROGRESS, OtaCampaign("j", "QUEUED", null).status)
        assertEquals(OtaStatus.COMPLETED, OtaCampaign("j", "SUCCEEDED", null).status)
        assertEquals(OtaStatus.FAILED, OtaCampaign("j", "TIMED_OUT", null).status)
        assertTrue(OtaCampaign.parseList(JsonObject(mapOf("payload" to JsonArray(emptyList())))).isEmpty())
    }
}
