package com.vasik96.compose.haierac.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** What the app can do with a firmware campaign (the hOn app's `OtaUpdateState`). */
enum class OtaStatus { AVAILABLE, IN_PROGRESS, COMPLETED, FAILED }

/** A firmware update offered for an appliance (`ota/v1/active-campaigns`). */
data class OtaCampaign(
    val jobId: String?,
    /** AWS IoT job state, e.g. `NOTIFIED`, `IN_PROGRESS`, `SUCCEEDED`. */
    val state: String?,
    /** Firmware version of the update, when the cloud says it. */
    val version: String?,
) {
    val status: OtaStatus
        get() = when (state?.uppercase()) {
            null, "CREATED", "NOTIFIED" -> OtaStatus.AVAILABLE
            "QUEUED", "IN_PROGRESS" -> OtaStatus.IN_PROGRESS
            "SUCCEEDED", "SUCCESSFUL" -> OtaStatus.COMPLETED
            else -> OtaStatus.FAILED
        }

    companion object {
        /** Reads the answer of `active-campaigns`: `{"payload": [...]}`. */
        fun parseList(response: JsonObject): List<OtaCampaign> {
            val items = when (val payload = response["payload"]) {
                is JsonArray -> payload
                is JsonObject -> (payload["campaigns"] ?: payload["jobs"]) as? JsonArray ?: JsonArray(listOf(payload))
                else -> JsonArray(emptyList())
            }
            return items.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val jobId = (obj["jobId"] ?: obj["id"]).primitiveContent()
                val state = (obj["state"] ?: obj["status"]).primitiveContent()
                if (jobId == null && state == null) return@mapNotNull null
                OtaCampaign(
                    jobId = jobId,
                    state = state,
                    version = obj.entries.firstOrNull { (key, value) ->
                        key.contains("version", ignoreCase = true) && value.primitiveContent() != null
                    }?.value.primitiveContent(),
                )
            }
        }
    }
}
