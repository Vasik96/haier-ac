package com.vasik96.compose.haierac.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Parameter definitions as returned by `commands/v1/retrieve`.
 *
 * Ported from pyhOn / gvigroux/hon: every parameter has a "typology" of
 * `range`, `enum` or `fixed`. Other typologies are not sent to the appliance.
 */
sealed interface HonParameter {
    val key: String

    /** The default value, as the API string representation. */
    val defaultValue: String

    /** Returns [raw] in canonical form if acceptable, or null. */
    fun accept(raw: String): String?

    /** Like [accept], but for values reported by the cloud: snaps them to something valid. */
    fun coerce(raw: String?): String

    /** JSON representation used when sending the command. */
    fun toJson(value: String): JsonElement
}

data class RangeParameter(
    override val key: String,
    val min: Double,
    val max: Double,
    val step: Double,
    val default: Double,
) : HonParameter {
    override val defaultValue: String get() = format(default)

    val isWholeNumbers: Boolean get() = isWhole(min) && isWhole(step)

    override fun accept(raw: String): String? {
        val v = parseNumber(raw) ?: return null
        if (v < min - EPS || v > max + EPS) return null
        val steps = (v - min) / step
        if (abs(steps - steps.roundToLong()) > EPS) return null
        return format(v)
    }

    override fun coerce(raw: String?): String {
        val v = raw?.let(::parseNumber) ?: return defaultValue
        return format(snap(v))
    }

    fun snap(v: Double): Double {
        val clamped = v.coerceIn(min, max)
        val steps = ((clamped - min) / step).roundToLong()
        return (min + steps * step).coerceIn(min, max)
    }

    // pyhOn sends every value as a string.
    override fun toJson(value: String): JsonElement = JsonPrimitive(format(parseNumber(value) ?: default))

    companion object {
        private const val EPS = 1e-6

        fun parseNumber(raw: String): Double? = raw.trim().replace(',', '.').toDoubleOrNull()

        fun isWhole(v: Double): Boolean = abs(v - v.roundToLong()) < EPS

        fun format(v: Double): String =
            if (isWhole(v)) v.roundToLong().toString()
            else BigDecimal(v).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }
}

data class EnumParameter(
    override val key: String,
    val values: List<String>,
    val default: String?,
) : HonParameter {
    /** Raw default, like pyhOn (e.g. `[standard]` for `programFamily`, which is sent as-is). */
    override val defaultValue: String
        get() = default?.takeIf { it.isNotEmpty() } ?: values.firstOrNull() ?: "0"

    override fun accept(raw: String): String? = when {
        raw in values -> raw
        // "1.0" reported for an enum of "1" (seen with some firmwares)
        else -> RangeParameter.parseNumber(raw)
            ?.takeIf(RangeParameter::isWhole)
            ?.let { it.roundToLong().toString() }
            ?.takeIf { it in values }
    }

    override fun coerce(raw: String?): String = raw?.let(::accept) ?: defaultValue

    override fun toJson(value: String): JsonElement = JsonPrimitive(value)
}

data class FixedParameter(
    override val key: String,
    val value: JsonPrimitive,
) : HonParameter {
    override val defaultValue: String get() = value.contentOrNull ?: "0"
    override fun accept(raw: String): String? = raw.takeIf { it == defaultValue }
    override fun coerce(raw: String?): String = defaultValue
    override fun toJson(value: String): JsonElement = JsonPrimitive(defaultValue)
}

/**
 * A command (e.g. `settings`, `startProgram`, `stopProgram`). Program-based
 * commands have one [HonCommand] per program, identified by [programKey]
 * (e.g. `PROGRAMS.AC.IOT_COOL`).
 */
data class HonCommand(
    val name: String,
    val programKey: String?,
    val parameters: Map<String, HonParameter>,
    val ancillaryParameters: Map<String, HonParameter>,
) {
    /** pyhOn's "clean" program name: `PROGRAMS.AC.IOT_COOL` -> `iot_cool`. */
    val programName: String? get() = programKey?.substringAfterLast('.')?.lowercase()

    /**
     * Builds the `parameters` object to send: the last state reported by the
     * appliance (coerced to valid values) overlaid with [overrides].
     *
     * @throws IllegalArgumentException if an override is not valid for this command.
     */
    fun buildParameters(state: Map<String, String>, overrides: Map<String, String>): JsonObject {
        val result = LinkedHashMap<String, JsonElement>()
        for ((key, parameter) in parameters) {
            val value = when {
                parameter is FixedParameter -> parameter.defaultValue
                key in overrides -> parameter.accept(overrides.getValue(key))
                    ?: throw IllegalArgumentException("Invalid value ${overrides[key]} for $key in $name")
                else -> parameter.coerce(state[key])
            }
            result[key] = parameter.toJson(value)
        }
        // pyhOn: the "prStr" parameter carries the program name for programs.
        if (programKey != null && parameters["prStr"] != null && parameters["prStr"] !is FixedParameter) {
            result["prStr"] = JsonPrimitive(programKey.uppercase())
        }
        return JsonObject(result)
    }

    fun buildAncillaryParameters(): JsonObject = JsonObject(
        ancillaryParameters
            .filterKeys { it != "programRules" }
            .mapValues { (_, p) -> p.toJson(p.defaultValue) }
    )

    /** Overrides restricted to the keys this command knows, and valid for it. */
    fun applicable(overrides: Map<String, String>): Map<String, String> =
        overrides.filter { (k, v) -> parameters[k]?.let { it !is FixedParameter && it.accept(v) != null } == true }

    companion object {
        fun parseParameters(obj: JsonObject?): Map<String, HonParameter> {
            if (obj == null) return emptyMap()
            val result = LinkedHashMap<String, HonParameter>()
            for ((key, element) in obj) {
                val attrs = element as? JsonObject ?: continue
                val parameter = when (attrs.string("typology")) {
                    "range" -> parseRange(key, attrs)
                    "enum" -> parseEnum(key, attrs)
                    "fixed" -> FixedParameter(key, attrs["fixedValue"] as? JsonPrimitive ?: JsonPrimitive("0"))
                    else -> null
                }
                if (parameter != null) result[key] = parameter
            }
            return result
        }

        private fun parseRange(key: String, attrs: JsonObject): RangeParameter? {
            val min = attrs.number("minimumValue") ?: 0.0
            val max = attrs.number("maximumValue") ?: min
            val step = attrs.number("incrementValue")?.takeIf { it > 0 } ?: 1.0
            val default = attrs.number("defaultValue") ?: min
            if (max < min) return null
            return RangeParameter(key, min, max, step, default.coerceIn(min, max))
        }

        private fun parseEnum(key: String, attrs: JsonObject): EnumParameter {
            val values = (attrs["enumValues"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .orEmpty()
            return EnumParameter(key, values, attrs.string("defaultValue"))
        }

        private fun JsonObject.string(name: String): String? =
            (this[name] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.number(name: String): Double? =
            string(name)?.let(RangeParameter::parseNumber)
    }
}

/** Everything `commands/v1/retrieve` told us about an appliance. */
data class HonCommandSet(
    val applianceOptions: JsonObject,
    /** Single commands by name, e.g. `settings`, `stopProgram`. */
    val commands: Map<String, HonCommand>,
    /** Program commands by command name, then by clean program name. */
    val programs: Map<String, Map<String, HonCommand>>,
) {
    val settings: HonCommand? get() = commands["settings"]
    val stop: HonCommand? get() = commands["stopProgram"]
    fun startProgram(program: String): HonCommand? = programs["startProgram"]?.get(program)
    val startPrograms: Set<String> get() = programs["startProgram"]?.keys.orEmpty()

    companion object {
        private val IGNORED = setOf("applianceModel", "options", "dictionaryId", "resultCode")

        fun parse(payload: JsonObject): HonCommandSet {
            val options = ((payload["applianceModel"] as? JsonObject)?.get("options") as? JsonObject)
                ?: JsonObject(emptyMap())
            val commands = LinkedHashMap<String, HonCommand>()
            val programs = LinkedHashMap<String, MutableMap<String, HonCommand>>()

            for ((name, element) in payload) {
                if (name in IGNORED) continue
                val obj = element as? JsonObject ?: continue
                val setParameters = obj["setParameters"] as? JsonObject
                when {
                    obj["parameters"] is JsonObject -> commands[name] = single(name, null, obj)
                    setParameters?.get("parameters") is JsonObject ->
                        commands[name] = single(name, null, setParameters)
                    else -> for ((programKey, programElement) in obj) {
                        val program = programElement as? JsonObject ?: continue
                        if (program["parameters"] !is JsonObject) continue
                        val command = single(name, programKey, program)
                        programs.getOrPut(name) { LinkedHashMap() }[command.programName!!] = command
                    }
                }
            }
            return HonCommandSet(options, commands, programs)
        }

        private fun single(name: String, programKey: String?, obj: JsonObject) = HonCommand(
            name = name,
            programKey = programKey,
            parameters = HonCommand.parseParameters(obj["parameters"] as? JsonObject),
            ancillaryParameters = HonCommand.parseParameters(obj["ancillaryParameters"] as? JsonObject),
        )
    }
}

/** Reads `payload.shadow.parameters.*.parNewVal` from `commands/v1/context`. */
fun parseShadow(payload: JsonObject): Map<String, String> {
    val parameters = ((payload["shadow"] as? JsonObject)?.get("parameters") as? JsonObject) ?: return emptyMap()
    return buildMap {
        for ((key, value) in parameters) {
            val v = (value as? JsonObject)?.get("parNewVal") ?: continue
            if (v is JsonPrimitive) v.contentOrNull?.let { put(key, it) }
        }
    }
}

internal fun JsonElement?.primitiveContent(): String? = (this as? JsonPrimitive)?.contentOrNull
