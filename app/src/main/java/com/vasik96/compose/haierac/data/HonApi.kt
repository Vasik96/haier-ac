package com.vasik96.compose.haierac.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.serialization.json.JsonPrimitive
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.concurrent.TimeUnit

class HonAuthException(message: String) : Exception(message)
class HonApiException(message: String) : Exception(message)

/** One appliance from `unified-api/v1/view/appliance-list`. */
data class Appliance(
    val macAddress: String,
    val typeId: Int,
    val typeName: String,
    val nickName: String?,
    val modelName: String?,
    val brand: String?,
    val code: String?,
    val modelId: String?,
    val eepromId: String?,
    val fwVersion: String?,
    val series: String?,
    val serialNumber: String?,
    /** MQTT topics with live updates for this appliance (from the appliance list). */
    val topics: List<String> = emptyList(),
) {
    val isAirConditioner: Boolean get() = typeId == TYPE_AC || typeName.equals("AC", ignoreCase = true)
    val displayName: String get() = nickName?.takeIf { it.isNotBlank() } ?: modelName ?: typeName

    /** The fields [fromJson] reads, for the disk cache. */
    fun toJson(): JsonObject = buildJsonObject {
        put("macAddress", macAddress)
        put("applianceTypeId", typeId.toString())
        put("applianceTypeName", typeName)
        nickName?.let { put("nickName", it) }
        modelName?.let { put("modelName", it) }
        brand?.let { put("brand", it) }
        code?.let { put("code", it) }
        modelId?.let { put("applianceModelId", it) }
        eepromId?.let { put("eepromId", it) }
        fwVersion?.let { put("fwVersion", it) }
        series?.let { put("series", it) }
        serialNumber?.let { put("serialNumber", it) }
        put("topics", buildJsonObject { put("subscribe", JsonArray(topics.map(::JsonPrimitive))) })
    }

    /** What `commands/v1/retrieve` depends on: when it changes, cached commands are stale. */
    val commandsKey: String
        get() = listOf(typeName, code, modelId, eepromId, fwVersion, series).joinToString("|")

    companion object {
        const val TYPE_AC = 11

        fun fromJson(obj: JsonObject): Appliance? {
            val mac = obj["macAddress"].primitiveContent() ?: return null
            val typeId = obj["applianceTypeId"].primitiveContent()?.toIntOrNull() ?: return null
            return Appliance(
                macAddress = mac,
                typeId = typeId,
                typeName = obj["applianceTypeName"].primitiveContent() ?: "",
                nickName = obj["nickName"].primitiveContent(),
                modelName = obj["modelName"].primitiveContent(),
                brand = obj["brand"].primitiveContent(),
                code = obj["code"].primitiveContent(),
                modelId = obj["applianceModelId"].primitiveContent(),
                eepromId = obj["eepromId"].primitiveContent(),
                fwVersion = obj["fwVersion"].primitiveContent(),
                series = obj["series"].primitiveContent(),
                serialNumber = obj["serialNumber"].primitiveContent(),
                topics = ((obj["topics"] as? JsonObject)?.get("subscribe") as? JsonArray)
                    ?.mapNotNull { it.primitiveContent() }
                    .orEmpty(),
            )
        }
    }
}

data class ApplianceContext(
    val parameters: Map<String, String>,
    val connected: Boolean,
)

/**
 * Client for the Haier hOn cloud.
 *
 * Login follows the CIAM flow (PKCE) that replaced the Salesforce login in
 * 2026-06, as implemented by https://github.com/gvigroux/hon. The command
 * protocol is the one of https://github.com/Andre0512/pyhOn.
 */
class HonApi(
    private val mobileId: String,
    private val client: OkHttpClient = defaultClient(),
    private val baseUrl: HttpUrl = API_URL.toHttpUrl(),
    /** Cached read-only host of the hOn app (`API_URL_CACHED`), used for firmware campaigns. */
    private val cacheUrl: HttpUrl = API_CACHE_URL.toHttpUrl(),
) {
    /** hOn tokens; kept (encrypted) between launches, so a quick restart skips the login. */
    data class Session(val cognitoToken: String, val idToken: String, val createdAt: Long)

    /** Called with every new session, to persist it. */
    @Volatile
    var onSession: (Session?) -> Unit = {}

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val authMutex = Mutex()
    private var credentials: Pair<String, String>? = null

    @Volatile
    private var session: Session? = null

    /** Logs in and keeps the credentials for automatic re-login (tokens expire after ~15 min). */
    suspend fun login(email: String, password: String) {
        authMutex.withLock {
            session = authorize(email, password).also { onSession(it) }
            credentials = email to password
        }
    }

    /**
     * Uses saved credentials; the login happens on the first request, unless [saved] tokens are
     * still fresh.
     */
    suspend fun useCredentials(email: String, password: String, saved: Session? = null) {
        authMutex.withLock {
            credentials = email to password
            session = saved?.takeIf { System.currentTimeMillis() - it.createdAt in 0 until SESSION_TIMEOUT_MS }
        }
    }

    suspend fun logout() {
        authMutex.withLock {
            session = null
            credentials = null
        }
        onSession(null)
    }

    suspend fun appliances(): List<Appliance> {
        val response = authed { s ->
            post(baseUrl.newBuilder().addPathSegments("unified-api/v1/view/appliance-list").build(),
                buildJsonObject { put("deviceId", mobileId) }, s)
        }
        val list = response.obj("modules")?.obj("applianceList")?.obj("payload")?.get("appliances") as? JsonArray
            ?: throw HonApiException("Unexpected appliance list response")
        return list.mapNotNull { (it as? JsonObject)?.let(Appliance::fromJson) }
    }

    suspend fun commands(appliance: Appliance): HonCommandSet =
        HonCommandSet.parse(commandsPayload(appliance))

    /** The raw answer of `commands/v1/retrieve`, as kept in the disk cache. */
    suspend fun commandsPayload(appliance: Appliance): JsonObject {
        val url = baseUrl.newBuilder()
            .addPathSegments("commands/v1/retrieve")
            .addQueryParameter("applianceType", appliance.typeName)
            .addQueryParameter("code", appliance.code.orEmpty())
            .addQueryParameter("applianceModelId", appliance.modelId.orEmpty())
            .addQueryParameter("firmwareId", appliance.eepromId.orEmpty())
            .addQueryParameter("macAddress", appliance.macAddress)
            .addQueryParameter("fwVersion", appliance.fwVersion.orEmpty())
            .addQueryParameter("os", OS)
            .addQueryParameter("appVersion", APP_VERSION)
            .addQueryParameter("series", appliance.series.orEmpty())
            .build()
        val payload = authed { s -> get(url, s) }.obj("payload") ?: JsonObject(emptyMap())
        val resultCode = payload["resultCode"].primitiveContent()
        if (resultCode != null && resultCode != "0") {
            throw HonApiException("The hOn cloud has no commands for this appliance (code $resultCode)")
        }
        return payload
    }

    suspend fun context(appliance: Appliance): ApplianceContext {
        val url = baseUrl.newBuilder()
            .addPathSegments("commands/v1/context")
            .addQueryParameter("macAddress", appliance.macAddress)
            .addQueryParameter("applianceType", appliance.typeName)
            .addQueryParameter("category", "CYCLE")
            .build()
        val payload = authed { s -> get(url, s) }.obj("payload") ?: JsonObject(emptyMap())
        val lastConn = payload.obj("lastConnEvent")?.get("category").primitiveContent()
        return ApplianceContext(
            parameters = parseShadow(payload),
            connected = lastConn == null || !lastConn.equals("DISCONNECTED", ignoreCase = true),
        )
    }

    /** Sends [command] with the given parameters. Throws if the cloud rejects it. */
    suspend fun send(
        appliance: Appliance,
        commandSet: HonCommandSet,
        command: HonCommand,
        parameters: JsonObject,
    ) {
        val body = commandBody(appliance, commandSet, command, parameters)
        val url = baseUrl.newBuilder().addPathSegments("commands/v1/send").build()
        val response = authed { s -> post(url, body, s) }
        val resultCode = response.obj("payload")?.get("resultCode").primitiveContent()
        if (resultCode != "0") {
            throw HonApiException("The appliance rejected the command (code ${resultCode ?: "unknown"})")
        }
    }

    /** The body of `commands/v1/send`; schedules carry the same object for their start and end. */
    private fun commandBody(
        appliance: Appliance,
        commandSet: HonCommandSet,
        command: HonCommand,
        parameters: JsonObject,
    ): JsonObject {
        val timestamp = TIMESTAMP_FORMAT.format(Instant.now().truncatedTo(ChronoUnit.MILLIS))
        return buildJsonObject {
            put("macAddress", appliance.macAddress)
            put("timestamp", timestamp)
            put("commandName", command.name)
            put("transactionId", "${appliance.macAddress}_$timestamp")
            put("applianceOptions", commandSet.applianceOptions)
            put("device", buildJsonObject {
                put("mobileId", mobileId)
                put("mobileOs", OS)
                put("osVersion", OS_VERSION)
                put("appVersion", APP_VERSION)
                put("deviceModel", DEVICE_MODEL)
            })
            put("attributes", buildJsonObject {
                put("channel", "mobileApp")
                put("origin", "standardProgram")
                put("energyLabel", "0")
            })
            put("ancillaryParameters", command.buildAncillaryParameters())
            put("parameters", parameters)
            put("applianceType", appliance.typeName)
            if (command.name == "startProgram" && command.programKey != null) {
                put("programName", command.programKey.uppercase())
            }
        }
    }

    /**
     * Renames [appliance] in the hOn cloud, as the official app does:
     * `PUT commands/v1/appliance/{macAddress}` with `{"nickName": name}`.
     * Check the name with [validateNickName] first.
     */
    suspend fun rename(appliance: Appliance, name: String) {
        val url = baseUrl.newBuilder()
            .addPathSegments("commands/v1/appliance")
            .addPathSegment(appliance.macAddress)
            .build()
        val body = buildJsonObject { put("nickName", name) }
        authed { s ->
            execute(Request.Builder().url(url).put(body.toString().toRequestBody(JSON_MEDIA)), s, requireBody = false)
        }
    }

    // --- Schedules (cron service, like the hOn app) ----------------------------------------------

    /** Scheduled programs of [appliance]: `GET cron/v1/air-conditioner/{mac}`. */
    suspend fun schedules(appliance: Appliance): List<AcSchedule> =
        AcSchedule.parseList(schedulesRaw(appliance)["payload"]).filterNot { it.maintenance }

    /** The raw answer of [schedules], to check its format. */
    suspend fun schedulesRaw(appliance: Appliance): JsonObject {
        val url = baseUrl.newBuilder()
            .addPathSegments("cron/v1/air-conditioner")
            .addPathSegment(appliance.macAddress)
            .build()
        return authed { s -> get(url, s) }
    }

    /**
     * Creates a schedule as `POST cron/v1/air-conditioner`: the cloud sends [startParameters] with
     * [start] (a `startProgram` command) and [stop] at the end time, like the hOn app.
     */
    suspend fun createSchedule(
        appliance: Appliance,
        commandSet: HonCommandSet,
        draft: ScheduleDraft,
        start: HonCommand,
        startParameters: JsonObject,
        stop: HonCommand?,
        stopParameters: JsonObject?,
        now: ZonedDateTime = ZonedDateTime.now(),
    ) {
        val url = baseUrl.newBuilder().addPathSegments("cron/v1/air-conditioner").build()
        authed { s -> post(url, scheduleBody(appliance, commandSet, draft, start, startParameters, stop, stopParameters, now), s) }
    }

    internal fun scheduleBody(
        appliance: Appliance,
        commandSet: HonCommandSet,
        draft: ScheduleDraft,
        start: HonCommand,
        startParameters: JsonObject,
        stop: HonCommand?,
        stopParameters: JsonObject?,
        now: ZonedDateTime,
    ): JsonObject {
        val days = if (draft.frequency == ScheduleFrequency.WEEKLY) draft.days else emptySet()
        val startAt = draft.start?.let { ScheduleDates.next(it, now, days) }
        val endAt = draft.end?.let { end -> startAt?.let { ScheduleDates.endAfter(it, end) } ?: ScheduleDates.next(end, now, days) }
        return buildJsonObject {
            // JavaScript's Date.getTimezoneOffset(): minutes behind UTC (-60 in Prague in winter).
            put("timezoneOffset", -now.offset.totalSeconds / 60)
            put("macAddress", appliance.macAddress)
            if (startAt != null) {
                put("scheduledProgram", start.programKey?.uppercase())
                // The hOn app sends tempSel as "24.00" here.
                val parameters = JsonObject(
                    startParameters.mapValues { (key, value) ->
                        if (key == "tempSel") {
                            value.primitiveContent()?.let(RangeParameter::parseNumber)
                                ?.let { JsonPrimitive(String.format(Locale.US, "%.2f", it)) } ?: value
                        } else {
                            value
                        }
                    }
                )
                put("setupStart", commandBody(appliance, commandSet, start, parameters))
            }
            if (endAt != null && stop != null && stopParameters != null) {
                put("setupEnd", commandBody(appliance, commandSet, stop, stopParameters))
            }
            put("frequency", draft.frequency.value)
            put("maintenance", false)
            put("dateISOstart", ScheduleDates.format(startAt ?: endAt!!))
            if (endAt != null) put("dateISOend", ScheduleDates.format(endAt))
            if (days.isNotEmpty()) {
                put("days", JsonArray(days.sorted().map { JsonPrimitive(it.value - 1) }))
            }
            put("isActive", true)
        }
    }

    /** Turns a schedule on or off: `PUT cron/v1/air-conditioner/{id}`, as the hOn app does. */
    suspend fun setScheduleActive(appliance: Appliance, schedule: AcSchedule, active: Boolean) {
        val url = baseUrl.newBuilder()
            .addPathSegments("cron/v1/air-conditioner")
            .addPathSegment(schedule.id)
            .build()
        val body = buildJsonObject {
            put("timezoneOffset", -ZonedDateTime.now().offset.totalSeconds / 60)
            put("macAddress", appliance.macAddress)
            put("maintenance", schedule.maintenance)
            put("isActive", active)
        }
        authed { s ->
            execute(Request.Builder().url(url).put(body.toString().toRequestBody(JSON_MEDIA)), s, requireBody = false)
        }
    }

    /** Deletes a schedule: `DELETE cron/v1/air-conditioner/{id}` with the MAC address in the body. */
    suspend fun deleteSchedule(appliance: Appliance, schedule: AcSchedule) {
        val url = baseUrl.newBuilder()
            .addPathSegments("cron/v1/air-conditioner")
            .addPathSegment(schedule.id)
            .build()
        val body = buildJsonObject {
            put("macAddress", appliance.macAddress)
            put("maintenance", schedule.maintenance)
            if (schedule.endsRunningProgram) put("scheduleEnd", true)
        }
        authed { s ->
            execute(Request.Builder().url(url).delete(body.toString().toRequestBody(JSON_MEDIA)), s, requireBody = false)
        }
    }

    // --- Firmware (OTA service, like the hOn app) ----------------------------------------------

    /** Firmware updates offered for [appliance]: `GET ota/v1/active-campaigns` on the cache host. */
    suspend fun firmwareCampaigns(appliance: Appliance): List<OtaCampaign> {
        val url = cacheUrl.newBuilder()
            .addPathSegments("ota/v1/active-campaigns")
            .addQueryParameter("macAddress", appliance.macAddress)
            .build()
        val response = authed { s -> executeAny(Request.Builder().url(url).get(), s) }
        return OtaCampaign.parseList(response)
    }

    /** Starts a firmware update: `POST ota/v1/update-ota-firmware` with the campaign job. */
    suspend fun updateFirmware(appliance: Appliance, campaign: OtaCampaign) {
        val jobId = campaign.jobId ?: throw HonApiException("This update has no job id")
        val url = baseUrl.newBuilder().addPathSegments("ota/v1/update-ota-firmware").build()
        val body = buildJsonObject {
            put("jobId", jobId)
            put("macAddresses", JsonArray(listOf(JsonPrimitive(appliance.macAddress))))
        }
        authed { s ->
            execute(Request.Builder().url(url).post(body.toString().toRequestBody(JSON_MEDIA)), s, requireBody = false)
        }
    }

    // --- Live updates ---------------------------------------------------------------------------

    /**
     * Live events of [appliances] over MQTT, the way the official app gets them: AWS IoT over a
     * WebSocket with the `candy-iot-authorizer` custom authorizer. Ends with an exception when the
     * connection drops; collect again to reconnect. [onConnected] runs once the topics are subscribed.
     */
    fun realtime(appliances: List<Appliance>, onConnected: () -> Unit = {}): Flow<RealtimeEvent> = flow {
        val session = currentSession(forceRefresh = false)
        val introspection = authed { s -> get(baseUrl.newBuilder().addPathSegments("auth/v1/introspection").build(), s) }
        val signature = introspection.obj("payload")?.get("tokenSigned").primitiveContent()
            ?: throw HonApiException("No MQTT signature from hOn")
        val idToken = this@HonApi.session?.idToken ?: session.idToken
        val userId = jwtSubject(idToken) ?: mobileId
        val topics = appliances.flatMap { a ->
            a.topics.ifEmpty {
                listOf(
                    "\$aws/events/presence/connected/${a.macAddress}",
                    "\$aws/events/presence/disconnected/${a.macAddress}",
                    "haier/things/${a.macAddress}/event/appliancestatus/update",
                )
            }
        }.distinct()
        if (topics.isEmpty()) return@flow
        val messages = mqttMessages(
            client = client,
            url = "wss://$MQTT_ENDPOINT/mqtt",
            headers = mapOf(
                "X-Amz-CustomAuthorizer-Name" to MQTT_AUTHORIZER,
                "X-Amz-CustomAuthorizer-Signature" to signature,
                "token" to idToken,
            ),
            // Same shape as the official app: <user>/<mobile id><connection number>.
            clientId = "$userId/${mobileId}1",
            topics = topics,
            onSubscribed = onConnected,
        )
        messages.collect { message ->
            parseRealtime(message, appliances)?.let { emit(it) }
        }
    }

    private fun parseRealtime(message: MqttMessage, appliances: List<Appliance>): RealtimeEvent? {
        val topic = message.topic
        val mac = appliances.firstOrNull { topic.contains(it.macAddress) }?.macAddress ?: return null
        return when {
            topic.startsWith("\$aws/events/presence/connected/") -> RealtimeEvent.Presence(mac, connected = true)
            topic.startsWith("\$aws/events/presence/disconnected/") -> RealtimeEvent.Presence(mac, connected = false)
            topic.endsWith("/event/appliancestatus/update") ->
                RealtimeEvent.Status(mac, parseStatusParameters(message.payload.decodeToString()))
            else -> null
        }
    }

    /** Values in a status message: `parameters` as a list of `{parName, parNewVal}` or a map. */
    internal fun parseStatusParameters(text: String): Map<String, String> {
        val obj = parseObject(text) ?: return emptyMap()
        val parameters = obj["parameters"] ?: obj.obj("payload")?.get("parameters") ?: return emptyMap()
        return when (parameters) {
            is JsonArray -> parameters.mapNotNull { item ->
                val p = item as? JsonObject ?: return@mapNotNull null
                val name = p["parName"].primitiveContent() ?: return@mapNotNull null
                val value = (p["parNewVal"] ?: p["parValue"]).primitiveContent() ?: return@mapNotNull null
                name to value
            }.toMap()
            is JsonObject -> parameters.mapNotNull { (name, value) ->
                val v = (value as? JsonObject)?.get("parNewVal")?.primitiveContent() ?: value.primitiveContent()
                v?.let { name to it }
            }.toMap()
            else -> emptyMap()
        }
    }

    private fun jwtSubject(jwt: String): String? = runCatching {
        val payload = jwt.split('.')[1]
        val decoded = java.util.Base64.getUrlDecoder().decode(payload.padEnd((payload.length + 3) / 4 * 4, '='))
        (json.parseToJsonElement(decoded.decodeToString()) as JsonObject)["sub"].primitiveContent()
    }.getOrNull()?.substringAfterLast('/')?.takeIf { it.isNotBlank() }

    // --- Authentication -------------------------------------------------------------------------

    private suspend fun authorize(email: String, password: String): Session = withContext(Dispatchers.IO) {
        val random = SecureRandom()
        val verifierBytes = ByteArray(64).also(random::nextBytes)
        val b64 = Base64.getUrlEncoder().withoutPadding()
        val codeVerifier = b64.encodeToString(verifierBytes)
        val codeChallenge = b64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        )

        // 1) Credentials -> one-time session id
        val authorizeUrl = baseUrl.newBuilder()
            .addPathSegments("ciam/authorize")
            .addQueryParameter("username", email)
            .addQueryParameter("password", password)
            .addQueryParameter("code_challenge", codeChallenge)
            .build()
        val sessionId = client.newCall(Request.Builder().url(authorizeUrl).header("User-Agent", USER_AGENT).build())
            .execute().use { response ->
                val text = response.body.string()
                val obj = parseObject(text)
                if (response.code == 401 || response.code == 400) {
                    throw HonAuthException(obj?.get("message").primitiveContent() ?: "Invalid email or password")
                }
                if (!response.isSuccessful) throw IOException("Login failed (HTTP ${response.code})")
                obj?.get("session_id").primitiveContent() ?: throw HonAuthException("Invalid email or password")
            }

        // 2) Session id + PKCE verifier -> tokens
        val tokenBody = buildJsonObject {
            put("session_id", sessionId)
            put("code_verifier", codeVerifier)
        }
        val tokenRequest = Request.Builder()
            .url(baseUrl.newBuilder().addPathSegments("ciam/token").build())
            .header("User-Agent", USER_AGENT)
            .post(tokenBody.toString().toRequestBody(JSON_MEDIA))
            .build()
        client.newCall(tokenRequest).execute().use { response ->
            val obj = parseObject(response.body.string())
            val tokens = obj?.obj("tokens")
            val cognito = tokens?.get("cognito_token").primitiveContent()
            val id = tokens?.get("id_token").primitiveContent()
            if (!response.isSuccessful || cognito == null || id == null) {
                throw HonAuthException(obj?.get("message").primitiveContent() ?: "Could not get hOn tokens")
            }
            Session(cognito, id, System.currentTimeMillis())
        }
    }

    private suspend fun currentSession(forceRefresh: Boolean): Session = authMutex.withLock {
        val existing = session
        if (!forceRefresh && existing != null &&
            System.currentTimeMillis() - existing.createdAt < SESSION_TIMEOUT_MS
        ) return existing
        val (email, password) = credentials ?: throw HonAuthException("Not signed in")
        authorize(email, password).also {
            session = it
            onSession(it)
        }
    }

    private class UnauthorizedException : IOException("Unauthorized")

    private suspend fun authed(block: suspend (Session) -> JsonObject): JsonObject {
        return try {
            block(currentSession(forceRefresh = false))
        } catch (_: UnauthorizedException) {
            block(currentSession(forceRefresh = true))
        }
    }

    // --- HTTP -----------------------------------------------------------------------------------

    private suspend fun get(url: HttpUrl, session: Session): JsonObject =
        execute(Request.Builder().url(url).get(), session)

    private suspend fun post(url: HttpUrl, body: JsonObject, session: Session): JsonObject =
        execute(Request.Builder().url(url).post(body.toString().toRequestBody(JSON_MEDIA)), session)

    private suspend fun execute(
        builder: Request.Builder,
        session: Session,
        requireBody: Boolean = true,
    ): JsonObject =
        withContext(Dispatchers.IO) {
            val request = builder
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "application/json")
                .header("cognito-token", session.cognitoToken)
                .header("id-token", session.idToken)
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) throw UnauthorizedException()
                val text = response.body.string()
                if (!response.isSuccessful) throw IOException("hOn request failed (HTTP ${response.code})")
                parseObject(text)
                    ?: if (requireBody) throw HonApiException("Unexpected response from hOn") else JsonObject(emptyMap())
            }
        }

    /** Like [execute], for answers that may be a JSON array; wrapped as `{"payload": ...}` when they are not an object. */
    private suspend fun executeAny(builder: Request.Builder, session: Session): JsonObject =
        withContext(Dispatchers.IO) {
            val request = builder
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "application/json")
                .header("cognito-token", session.cognitoToken)
                .header("id-token", session.idToken)
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) throw UnauthorizedException()
                val text = response.body.string()
                if (!response.isSuccessful) throw IOException("hOn request failed (HTTP ${response.code})")
                val element = runCatching { json.parseToJsonElement(text) }.getOrNull()
                    ?: throw HonApiException("Unexpected response from hOn")
                element as? JsonObject ?: JsonObject(mapOf("payload" to element))
            }
        }

    private fun parseObject(text: String): JsonObject? =
        runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()

    private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject

    companion object {
        const val API_URL = "https://api-iot.he.services"
        const val API_CACHE_URL = "https://api-cache-iot.he.services"
        private const val MQTT_ENDPOINT = "a30f6tqw0oh1x0-ats.iot.eu-west-1.amazonaws.com"
        private const val MQTT_AUTHORIZER = "candy-iot-authorizer"
        const val APP_VERSION = "2.27.9"
        const val OS_VERSION = 31
        const val OS = "android"
        const val DEVICE_MODEL = "exynos9820"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/102.0.0.0 Safari/537.36"
        private const val SESSION_TIMEOUT_MS = 10 * 60 * 1000L
        private val JSON_MEDIA = "application/json".toMediaType()
        private val TIMESTAMP_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .build()
    }
}

/** Why a nickname can't be used; the same rules as the official hOn app. */
enum class NickNameError { TooShort, SpecialCharacters, Duplicate }

/** Characters the hOn app refuses in a nickname. */
private val NICKNAME_FORBIDDEN = Regex("""[!@#$%^&*(),.?":{}|<>£/=+]""")

const val NICKNAME_MIN_LENGTH = 3

fun validateNickName(name: String, others: Collection<String>): NickNameError? = when {
    name.length < NICKNAME_MIN_LENGTH -> NickNameError.TooShort
    NICKNAME_FORBIDDEN.containsMatchIn(name) -> NickNameError.SpecialCharacters
    others.any { it.equals(name, ignoreCase = false) } -> NickNameError.Duplicate
    else -> null
}

/** A live event from the hOn cloud. */
sealed interface RealtimeEvent {
    val mac: String

    /** The appliance reported a change; [parameters] has the new values it carried (may be empty). */
    data class Status(override val mac: String, val parameters: Map<String, String>) : RealtimeEvent

    /** The appliance went on or offline. */
    data class Presence(override val mac: String, val connected: Boolean) : RealtimeEvent
}
