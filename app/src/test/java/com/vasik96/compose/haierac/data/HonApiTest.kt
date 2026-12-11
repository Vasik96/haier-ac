package com.vasik96.compose.haierac.data

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64

class HonApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: HonApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = HonApi(mobileId = "0123456789abcdef", baseUrl = server.url("/"))
    }

    @After
    fun tearDown() = server.close()

    private fun json(body: String, code: Int = 200) =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    private fun enqueueLogin() {
        server.enqueue(json("""{"session_id":"sess-1"}"""))
        server.enqueue(json("""{"tokens":{"cognito_token":"cog","id_token":"idt","refresh_token":"r"}}"""))
    }

    @Test
    fun loginUsesPkceAndSendsTokens() = runTest {
        enqueueLogin()
        server.enqueue(json(
            """{"modules":{"applianceList":{"payload":{"appliances":[
              {"macAddress":"aa-bb","applianceTypeId":11,"applianceTypeName":"AC","nickName":"Bedroom",
               "modelName":"AS25","brand":"haier","code":"c","applianceModelId":1234,"eepromId":"e","fwVersion":"1.0","series":"s"},
              {"applianceTypeId":1}
            ]}}}}"""
        ))

        api.login("user@example.com", "p&ss word")
        val appliances = api.appliances()

        val authorize = server.takeRequest()
        assertEquals("/ciam/authorize", authorize.url.encodedPath)
        assertEquals("user@example.com", authorize.url.queryParameter("username"))
        assertEquals("p&ss word", authorize.url.queryParameter("password"))
        val challenge = authorize.url.queryParameter("code_challenge")!!

        val token = server.takeRequest()
        assertEquals("/ciam/token", token.url.encodedPath)
        val tokenBody = Json.parseToJsonElement(token.body!!.utf8()).jsonObject
        assertEquals("sess-1", (tokenBody["session_id"] as JsonPrimitive).content)
        val verifier = (tokenBody["code_verifier"] as JsonPrimitive).content
        val expected = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        assertEquals(expected, challenge)

        val list = server.takeRequest()
        assertEquals("/unified-api/v1/view/appliance-list", list.url.encodedPath)
        assertEquals("cog", list.headers["cognito-token"])
        assertEquals("idt", list.headers["id-token"])

        assertEquals(1, appliances.size) // the entry without a MAC address is skipped
        val ac = appliances.single()
        assertTrue(ac.isAirConditioner)
        assertEquals("Bedroom", ac.displayName)
        assertEquals("1234", ac.modelId)
    }

    @Test
    fun wrongPasswordIsAuthError() = runTest {
        server.enqueue(json("""{"message":"Invalid username or password","code":"AUTH-INV-PARAM"}""", code = 401))
        try {
            api.login("user@example.com", "bad")
            fail("Expected HonAuthException")
        } catch (e: HonAuthException) {
            assertEquals("Invalid username or password", e.message)
        }
    }

    @Test
    fun reauthenticatesOn401() = runTest {
        enqueueLogin()
        server.enqueue(json("{}", code = 401))
        enqueueLogin()
        server.enqueue(json("""{"modules":{"applianceList":{"payload":{"appliances":[]}}}}"""))

        api.login("user@example.com", "pw")
        assertEquals(0, api.appliances().size)
        assertEquals(6, server.requestCount)
    }

    @Test
    fun sendBuildsPyhOnPayload() = runTest {
        enqueueLogin()
        server.enqueue(json("""{"payload":{"resultCode":"0"}}"""))
        api.login("user@example.com", "pw")

        val appliance = Appliance("aa-bb", 11, "AC", null, null, null, null, null, null, null, null, null)
        val program = HonCommand(
            name = "startProgram",
            programKey = "PROGRAMS.AC.IOT_COOL",
            parameters = mapOf("machMode" to FixedParameter("machMode", JsonPrimitive("1"))),
            ancillaryParameters = mapOf(
                "programFamily" to EnumParameter("programFamily", listOf("standard"), "[standard]"),
                "programRules" to FixedParameter("programRules", JsonPrimitive("x")),
            ),
        )
        val set = HonCommandSet(JsonObject(emptyMap()), emptyMap(), mapOf("startProgram" to mapOf("iot_cool" to program)))
        api.send(appliance, set, program, buildJsonObject { put("machMode", "1") })

        server.takeRequest(); server.takeRequest()
        val send = server.takeRequest()
        assertEquals("/commands/v1/send", send.url.encodedPath)
        val body = Json.parseToJsonElement(send.body!!.utf8()).jsonObject
        assertEquals("aa-bb", (body["macAddress"] as JsonPrimitive).content)
        assertEquals("startProgram", (body["commandName"] as JsonPrimitive).content)
        assertEquals("PROGRAMS.AC.IOT_COOL", (body["programName"] as JsonPrimitive).content)
        assertEquals("AC", (body["applianceType"] as JsonPrimitive).content)
        val timestamp = (body["timestamp"] as JsonPrimitive).content
        assertTrue(timestamp, Regex("""\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z""").matches(timestamp))
        assertEquals("aa-bb_$timestamp", (body["transactionId"] as JsonPrimitive).content)
        val ancillary = body["ancillaryParameters"]!!.jsonObject
        assertEquals("[standard]", (ancillary["programFamily"] as JsonPrimitive).content)
        assertNull(ancillary["programRules"])
        assertEquals("1", (body["parameters"]!!.jsonObject["machMode"] as JsonPrimitive).content)
        assertEquals("mobileApp", (body["attributes"]!!.jsonObject["channel"] as JsonPrimitive).content)
    }

    @Test
    fun rejectedCommandThrows() = runTest {
        enqueueLogin()
        server.enqueue(json("""{"payload":{"resultCode":"1"}}"""))
        api.login("user@example.com", "pw")
        val appliance = Appliance("aa-bb", 11, "AC", null, null, null, null, null, null, null, null, null)
        val command = HonCommand("settings", null, emptyMap(), emptyMap())
        val set = HonCommandSet(JsonObject(emptyMap()), mapOf("settings" to command), emptyMap())
        try {
            api.send(appliance, set, command, JsonObject(emptyMap()))
            fail("Expected HonApiException")
        } catch (_: HonApiException) {
        }
    }

    @Test
    fun contextReadsShadowAndConnection() = runTest {
        enqueueLogin()
        server.enqueue(json(
            """{"payload":{"resultCode":"0","shadow":{"parameters":{"tempSel":{"parNewVal":"22.00"}}},
               "lastConnEvent":{"category":"DISCONNECTED"}}}"""
        ))
        api.login("user@example.com", "pw")
        val appliance = Appliance("aa-bb", 11, "AC", null, null, null, null, null, null, null, null, null)
        val context = api.context(appliance)
        assertEquals("22.00", context.parameters["tempSel"])
        assertEquals(false, context.connected)
        server.takeRequest(); server.takeRequest()
        val request = server.takeRequest()
        assertEquals("CYCLE", request.url.queryParameter("category"))
        assertEquals("AC", request.url.queryParameter("applianceType"))
    }

    @Test
    fun renamePutsNickNameLikeTheOfficialApp() = runTest {
        enqueueLogin()
        // The response body may be empty; that is still a success.
        server.enqueue(MockResponse.Builder().code(200).body("").build())
        api.login("user@example.com", "pw")

        val appliance = Appliance("aa-bb-cc", 11, "AC", "Old", null, null, null, null, null, null, null, null)
        api.rename(appliance, "Ložnice")

        server.takeRequest(); server.takeRequest()
        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/commands/v1/appliance/aa-bb-cc", request.url.encodedPath)
        assertEquals("cog", request.headers["cognito-token"])
        assertEquals("idt", request.headers["id-token"])
        val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals(buildJsonObject { put("nickName", "Ložnice") }, body)
    }

    @Test
    fun renameFailureThrows() = runTest {
        enqueueLogin()
        server.enqueue(json("""{"message":"bad"}""", code = 400))
        api.login("user@example.com", "pw")
        val appliance = Appliance("aa-bb-cc", 11, "AC", "Old", null, null, null, null, null, null, null, null)
        try {
            api.rename(appliance, "Nový")
            fail("expected an exception")
        } catch (_: java.io.IOException) {
        }
    }

    @Test
    fun nickNameValidationMatchesHonApp() {
        assertEquals(NickNameError.TooShort, validateNickName("ab", emptyList()))
        assertEquals(NickNameError.SpecialCharacters, validateNickName("Klima #1", emptyList()))
        assertEquals(NickNameError.SpecialCharacters, validateNickName("A/C pokoj", emptyList()))
        assertEquals(NickNameError.Duplicate, validateNickName("Obývák", listOf("Obývák")))
        // Dashes, digits, spaces and diacritics are allowed (in the hOn regex "*-+" is a range, not a dash).
        assertNull(validateNickName("Klima Vašek-2", listOf("Kuchyň")))
    }
}
