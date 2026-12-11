package com.vasik96.compose.haierac.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/** The last state we saw of an air conditioner. Its commands are in their own file: they are big and rarely change. */
data class CachedDevice(
    val state: Map<String, String>,
    val connected: Boolean,
)

/** The raw answer of `commands/v1/retrieve`, valid while the appliance's [Appliance.commandsKey] stays the same. */
data class CachedCommands(val key: String, val savedAt: Long, val payload: JsonObject)

data class CachedAccount(
    val email: String,
    val appliances: List<Appliance>,
    val selectedMac: String?,
    val devices: Map<String, CachedDevice>,
)

/**
 * The last data of the signed-in account on disk, so the app shows it at launch at once and only
 * refreshes it from the cloud (stale-while-revalidate). Kept out of backups.
 */
class AppCache(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "hon_cache.json"))
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var current: CachedAccount? = null

    /** The cache of [email], or null (another account, nothing saved, or unreadable). */
    suspend fun load(email: String): CachedAccount? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val account = runCatching { decode(json.parseToJsonElement(file.readFully().decodeToString()) as JsonObject) }
                .getOrNull()
            account?.takeIf { it.email.equals(email, ignoreCase = true) }.also { current = it }
        }
    }

    /** Changes the cache and writes it in the background of the caller's coroutine. */
    suspend fun update(email: String, transform: (CachedAccount) -> CachedAccount) = mutex.withLock {
        val base = current?.takeIf { it.email.equals(email, ignoreCase = true) }
            ?: CachedAccount(email, emptyList(), null, emptyMap())
        val updated = transform(base)
        if (updated == current) return@withLock
        current = updated
        withContext(Dispatchers.IO) { write(file, encode(updated)) }
    }

    suspend fun clear() = mutex.withLock {
        current = null
        withContext(Dispatchers.IO) {
            file.delete()
            commandsDir.listFiles()?.forEach { it.delete() }
        }
    }

    suspend fun loadCommands(mac: String): CachedCommands? = withContext(Dispatchers.IO) {
        runCatching {
            val obj = json.parseToJsonElement(commandsFile(mac).readFully().decodeToString()) as JsonObject
            CachedCommands(
                key = obj["key"].primitiveContent() ?: return@runCatching null,
                savedAt = (obj["savedAt"] as? JsonPrimitive)?.longOrNull ?: 0,
                payload = obj["payload"] as? JsonObject ?: return@runCatching null,
            )
        }.getOrNull()
    }

    suspend fun saveCommands(mac: String, commands: CachedCommands) = withContext(Dispatchers.IO) {
        commandsDir.mkdirs()
        write(commandsFile(mac), buildJsonObject {
            put("key", commands.key)
            put("savedAt", commands.savedAt)
            put("payload", commands.payload)
        })
    }

    private val commandsDir = File(context.noBackupFilesDir, "hon_commands")

    private fun commandsFile(mac: String) =
        AtomicFile(File(commandsDir, mac.filter { it.isLetterOrDigit() } + ".json"))

    private fun write(target: AtomicFile, content: JsonObject) {
        val out = target.startWrite()
        try {
            out.write(content.toString().encodeToByteArray())
            target.finishWrite(out)
        } catch (_: Exception) {
            target.failWrite(out)
        }
    }

    private fun encode(account: CachedAccount): JsonObject = buildJsonObject {
        put("version", VERSION)
        put("email", account.email)
        account.selectedMac?.let { put("selectedMac", it) }
        put("appliances", JsonArray(account.appliances.map { it.toJson() }))
        put("devices", JsonObject(account.devices.mapValues { (_, d) ->
            buildJsonObject {
                put("state", JsonObject(d.state.mapValues { JsonPrimitive(it.value) }))
                put("connected", d.connected)
            }
        }))
    }

    private fun decode(obj: JsonObject): CachedAccount? {
        if ((obj["version"] as? JsonPrimitive)?.longOrNull != VERSION.toLong()) return null
        val email = obj["email"].primitiveContent() ?: return null
        val appliances = (obj["appliances"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.let(Appliance::fromJson) }
        val devices = (obj["devices"] as? JsonObject).orEmpty().mapNotNull { (mac, element) ->
            val d = element as? JsonObject ?: return@mapNotNull null
            mac to CachedDevice(
                state = (d["state"] as? JsonObject).orEmpty()
                    .mapNotNull { (k, v) -> v.primitiveContent()?.let { k to it } }.toMap(),
                connected = (d["connected"] as? JsonPrimitive)?.booleanOrNull ?: true,
            )
        }.toMap()
        return CachedAccount(email, appliances, obj["selectedMac"].primitiveContent(), devices)
    }

    private companion object {
        const val VERSION = 1
    }
}
