package com.vasik96.compose.haierac.data

/** Operating modes. Values from gvigroux/hon and Andre0512/hon (`machMode`, `iot_*` programs). */
enum class AcMode(val program: String, val machModeValues: List<String>) {
    AUTO("iot_auto", listOf("0")),
    COOL("iot_cool", listOf("1")),
    DRY("iot_dry", listOf("2", "3")),
    HEAT("iot_heat", listOf("4")),
    FAN("iot_fan", listOf("6", "5"));

    companion object {
        fun fromMachMode(value: String?): AcMode? =
            value?.let(RangeParameter::parseNumber)?.toInt()?.let { v -> entries.firstOrNull { v.toString() in it.machModeValues } }
    }
}

/** `windSpeed` values: 1 high, 2 medium, 3 low, 4/5 auto. */
enum class FanSpeed(val values: List<String>) {
    AUTO(listOf("5", "4")),
    LOW(listOf("3")),
    MEDIUM(listOf("2")),
    HIGH(listOf("1"));

    companion object {
        fun fromValue(value: String?): FanSpeed? =
            value?.let(RangeParameter::parseNumber)?.toInt()?.let { v -> entries.firstOrNull { v.toString() in it.values } }
    }
}

/**
 * On/off features of the `settings` command, shown when the appliance supports them.
 * [TURBO] is what the hOn app calls "Rapid mode" (`rapidMode`); [UV] is `healthMode`, the UV lamp
 * (the hOn `IOT_UV_*` programs turn it on).
 */
enum class AcFeature(val key: String) {
    TURBO("rapidMode"),
    QUIET("muteStatus"),
    SLEEP("silentSleepStatus"),
    ECO("ecoMode"),
    UV("healthMode"),
    FROST_GUARD("10degreeHeatingStatus"),
    DISPLAY("screenDisplayStatus"),
}

/** Louver axes. Each one either swings or stays at a fixed position (1..n, as numbered by the hOn app). */
enum class AirflowAxis(val key: String, val swingValue: String) {
    VERTICAL("windDirectionVertical", "8"),
    HORIZONTAL("windDirectionHorizontal", "7"),
}

/** Louver setting of one axis: swinging, or fixed at [position] (1-based). */
data class Airflow(val swing: Boolean, val position: Int?)

/** "Eco Pilot" (`humanSensingStatus`): the presence sensor steers the air away from or towards people. */
enum class EcoPilot(val value: String) {
    OFF("0"),
    AVOID("1"),
    FOLLOW("2"),
}

/** Self-cleaning programs of the hOn app. */
enum class SelfClean(val program: String, val statusKey: String) {
    STANDARD("iot_self_clean", "selfCleaningStatus"),
    STERI_56("iot_self_clean_56", "selfCleaning56Status"),
}

/** A command to send, with the values to change. */
data class CommandPlan(val command: HonCommand, val overrides: Map<String, String>)

/** Snapshot of an air conditioner, derived from its command set and last reported state. */
data class AcStatus(
    val power: Boolean,
    val mode: AcMode?,
    val targetTemperature: Double?,
    val indoorTemperature: Double?,
    val outdoorTemperature: Double?,
    val indoorHumidity: Double?,
    val fanSpeed: FanSpeed?,
    val features: Map<AcFeature, Boolean>,
    val airflow: Map<AirflowAxis, Airflow> = emptyMap(),
    val ecoPilot: EcoPilot? = null,
    /** The self-clean program that is running, if any. */
    val selfCleaning: SelfClean? = null,
)

class AirConditioner(val commands: HonCommandSet) {

    private val settings: HonCommand? = commands.settings

    val temperatureRange: RangeParameter? = settings?.parameters?.get(TEMP) as? RangeParameter

    val modes: List<AcMode> = AcMode.entries.filter { modePlanFor(it, includePower = true) != null }

    val fanSpeeds: List<FanSpeed> = FanSpeed.entries.filter { fanValue(it) != null }

    /** Real appliances declare these as `range` 0..1; some as `enum`. Fixed ones are not supported. */
    val features: List<AcFeature> = AcFeature.entries.filter { feature ->
        val p = settings?.parameters?.get(feature.key)
        p != null && p !is FixedParameter && p.accept("0") != null && p.accept("1") != null
    }

    /**
     * Fixed louver positions per axis, in the order the appliance lists them; position n is
     * `positions[n - 1]`. Matches the hOn app ("Position 1".."Position 5", e.g. `0,3,4,5,6` horizontally).
     */
    val airflowPositions: Map<AirflowAxis, List<String>> = AirflowAxis.entries.associateWith { axis ->
        enumParam(axis.key)?.values?.filter { it != axis.swingValue }.orEmpty()
    }.filterValues { it.isNotEmpty() }

    /** Axes that can be set (swing and/or positions). */
    val airflowAxes: List<AirflowAxis> = AirflowAxis.entries.filter { it in airflowPositions || supportsSwing(it) }

    fun supportsSwing(axis: AirflowAxis): Boolean = enumParam(axis.key)?.values?.contains(axis.swingValue) == true

    /** Eco Pilot options, when `humanSensingStatus` can be set. */
    val ecoPilotOptions: List<EcoPilot> = settings?.parameters?.get(HUMAN_SENSING)
        ?.takeIf { it !is FixedParameter }
        ?.let { p -> EcoPilot.entries.filter { p.accept(it.value) != null } }
        ?.takeIf { EcoPilot.OFF in it && it.size > 1 }
        .orEmpty()

    /** Self-clean programs this appliance offers. */
    val selfCleanPrograms: List<SelfClean> = SelfClean.entries.filter { commands.startProgram(it.program) != null }

    /**
     * On real appliances `settings` has `onOffStatus` fixed to 1: sending any setting
     * also turns the air conditioner on.
     */
    val settingsTurnOn: Boolean =
        (settings?.parameters?.get(ON_OFF) as? FixedParameter)?.defaultValue?.let(RangeParameter::parseNumber) == 1.0

    val canPowerOn: Boolean get() = powerOnPlan(emptyMap()) != null
    val canPowerOff: Boolean get() = powerOffPlan() != null

    fun status(state: Map<String, String>): AcStatus {
        fun num(key: String) = state[key]?.let(RangeParameter::parseNumber)
        return AcStatus(
            power = num(ON_OFF)?.toInt() == 1,
            mode = AcMode.fromMachMode(state[MACH_MODE]),
            targetTemperature = num(TEMP),
            indoorTemperature = num("tempIndoor"),
            outdoorTemperature = num("tempOutdoor"),
            indoorHumidity = num("humidityIndoor")?.takeIf { it > 0 },
            fanSpeed = FanSpeed.fromValue(state[WIND_SPEED]),
            features = features.associateWith { num(it.key)?.toInt() == 1 },
            airflow = airflowAxes.mapNotNull { axis ->
                val value = num(axis.key)?.toInt()?.toString() ?: return@mapNotNull null
                val index = airflowPositions[axis]?.indexOf(value) ?: -1
                axis to Airflow(swing = value == axis.swingValue, position = (index + 1).takeIf { it > 0 })
            }.toMap(),
            ecoPilot = num(HUMAN_SENSING)?.toInt()?.toString()?.let { v -> EcoPilot.entries.firstOrNull { it.value == v } },
            selfCleaning = SelfClean.entries.firstOrNull { num(it.statusKey)?.toInt() == 1 },
        )
    }

    // --- Command plans --------------------------------------------------------------------------

    fun powerOnPlan(state: Map<String, String>): CommandPlan? {
        commands.startProgram(SIMPLE_START)?.let { return CommandPlan(it, it.applicable(mapOf(ON_OFF to "1"))) }
        settings?.let { s ->
            if (s.applicable(mapOf(ON_OFF to "1")).isNotEmpty()) return CommandPlan(s, mapOf(ON_OFF to "1"))
        }
        val mode = AcMode.fromMachMode(state[MACH_MODE]) ?: modes.firstOrNull() ?: return null
        return modePlanFor(mode, includePower = true)
    }

    fun powerOffPlan(): CommandPlan? {
        commands.stop?.let { return CommandPlan(it, it.applicable(mapOf(ON_OFF to "0"))) }
        val s = settings ?: return null
        return if (s.applicable(mapOf(ON_OFF to "0")).isNotEmpty()) CommandPlan(s, mapOf(ON_OFF to "0")) else null
    }

    /** Switching mode also turns the appliance on, like the hOn app. */
    fun modePlan(mode: AcMode): CommandPlan? = modePlanFor(mode, includePower = true)

    private fun modePlanFor(mode: AcMode, includePower: Boolean): CommandPlan? {
        commands.startProgram(mode.program)?.let { program ->
            val overrides = buildMap {
                if (includePower) put(ON_OFF, "1")
                machModeValue(program, mode)?.let { put(MACH_MODE, it) }
            }
            return CommandPlan(program, program.applicable(overrides))
        }
        val s = settings ?: return null
        val value = machModeValue(s, mode) ?: return null
        val overrides = buildMap {
            put(MACH_MODE, value)
            if (includePower) putAll(s.applicable(mapOf(ON_OFF to "1")))
        }
        return CommandPlan(s, overrides)
    }

    fun temperaturePlan(value: Double): CommandPlan? {
        val s = settings ?: return null
        val range = temperatureRange ?: return null
        return CommandPlan(s, mapOf(TEMP to RangeParameter.format(range.snap(value))))
    }

    fun fanPlan(speed: FanSpeed): CommandPlan? {
        val s = settings ?: return null
        return fanValue(speed)?.let { CommandPlan(s, mapOf(WIND_SPEED to it)) }
    }

    /**
     * Like the hOn app, Rapid mode excludes the silent and night modes: turning one on turns the
     * others off.
     */
    fun featurePlan(feature: AcFeature, on: Boolean): CommandPlan? {
        val s = settings ?: return null
        if (feature !in features) return null
        val overrides = buildMap {
            put(feature.key, if (on) "1" else "0")
            if (on) {
                val excluded = when (feature) {
                    AcFeature.TURBO -> listOf(AcFeature.QUIET, AcFeature.SLEEP)
                    AcFeature.QUIET, AcFeature.SLEEP -> listOf(AcFeature.TURBO)
                    else -> emptyList()
                }
                excluded.filter { it in features }.forEach { put(it.key, "0") }
            }
        }
        return CommandPlan(s, overrides)
    }

    /** Sets the louvers of [axis]: swinging when [position] is null, else fixed at position 1..n. */
    fun airflowPlan(axis: AirflowAxis, position: Int?): CommandPlan? {
        val s = settings ?: return null
        val value = if (position == null) {
            axis.swingValue.takeIf { supportsSwing(axis) }
        } else {
            airflowPositions[axis]?.getOrNull(position - 1)
        }
        return value?.let { CommandPlan(s, mapOf(axis.key to it)) }
    }

    fun ecoPilotPlan(option: EcoPilot): CommandPlan? {
        val s = settings ?: return null
        if (option !in ecoPilotOptions) return null
        return CommandPlan(s, mapOf(HUMAN_SENSING to option.value))
    }

    /** Starts a self-clean program (it turns the appliance on and runs on its own). */
    fun selfCleanPlan(kind: SelfClean): CommandPlan? {
        val program = commands.startProgram(kind.program) ?: return null
        return CommandPlan(program, program.applicable(mapOf(ON_OFF to "1")))
    }

    /** The program that a schedule starts for [mode]. */
    fun scheduleProgram(mode: AcMode): HonCommand? = commands.startProgram(mode.program)

    /** Modes that can be scheduled (each needs its own program). */
    val schedulableModes: List<AcMode> get() = AcMode.entries.filter { commands.startProgram(it.program) != null }

    // --- Helpers --------------------------------------------------------------------------------

    private fun enumParam(key: String) = settings?.parameters?.get(key) as? EnumParameter

    private fun machModeValue(command: HonCommand, mode: AcMode): String? =
        when (val p = command.parameters[MACH_MODE]) {
            null -> null
            is FixedParameter -> null
            else -> mode.machModeValues.firstOrNull { p.accept(it) != null }
        }

    private fun fanValue(speed: FanSpeed): String? {
        val p = enumParam(WIND_SPEED) ?: return null
        return speed.values.firstOrNull { it in p.values }
    }

    companion object {
        const val ON_OFF = "onOffStatus"
        const val MACH_MODE = "machMode"
        const val TEMP = "tempSel"
        const val WIND_SPEED = "windSpeed"
        const val SIMPLE_START = "iot_simple_start"
        const val HUMAN_SENSING = "humanSensingStatus"
    }
}
