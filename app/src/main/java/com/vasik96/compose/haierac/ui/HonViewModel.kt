package com.vasik96.compose.haierac.ui

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.util.Log
import com.vasik96.compose.haierac.data.RealtimeEvent
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import com.vasik96.compose.haierac.R
import com.vasik96.compose.haierac.data.AirConditioner
import com.vasik96.compose.haierac.data.AcSchedule
import com.vasik96.compose.haierac.data.OtaCampaign
import com.vasik96.compose.haierac.data.ScheduleDraft
import com.vasik96.compose.haierac.data.SelfClean
import android.content.pm.ApplicationInfo
import com.vasik96.compose.haierac.data.Appliance
import com.vasik96.compose.haierac.data.CommandPlan
import com.vasik96.compose.haierac.data.CredentialStore
import com.vasik96.compose.haierac.data.Credentials
import com.vasik96.compose.haierac.data.HonApi
import com.vasik96.compose.haierac.data.HonApiException
import com.vasik96.compose.haierac.data.HonAuthException
import com.vasik96.compose.haierac.data.NickNameError
import com.vasik96.compose.haierac.data.validateNickName
import com.vasik96.compose.haierac.data.RangeParameter
import com.vasik96.compose.haierac.data.AppCache
import com.vasik96.compose.haierac.data.CachedAccount
import com.vasik96.compose.haierac.data.CachedCommands
import com.vasik96.compose.haierac.data.CachedDevice
import com.vasik96.compose.haierac.data.HonCommandSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.IOException

enum class Phase { Starting, LoggedOut, LoggedIn }

/** A message for the user: a string resource, or a message from the hOn cloud. */
data class UiMessage(@param:StringRes val resId: Int, val detail: String? = null)

data class DeviceState(
    val appliance: Appliance,
    val ac: AirConditioner? = null,
    val state: Map<String, String> = emptyMap(),
    val connected: Boolean = true,
    val loading: Boolean = true,
    val error: UiMessage? = null,
    val sending: Boolean = false,
    /** False while [state] is the last one saved on disk and the cloud hasn't answered yet. */
    val fresh: Boolean = true,
    /** Target temperature chosen in the app, not sent yet (debounced). */
    val pendingTemperature: Double? = null,
    val schedules: Loadable<List<AcSchedule>> = Loadable(),
    val firmware: Loadable<List<OtaCampaign>> = Loadable(),
)

/** Data loaded on demand: null [value] until the first load. */
data class Loadable<T>(
    val value: T? = null,
    val loading: Boolean = false,
    val error: UiMessage? = null,
)

data class AppState(
    val phase: Phase = Phase.Starting,
    val loginBusy: Boolean = false,
    val loginError: UiMessage? = null,
    val email: String = "",
    val appliances: List<Appliance> = emptyList(),
    val appliancesLoading: Boolean = false,
    val appliancesError: UiMessage? = null,
    val selectedMac: String? = null,
    val devices: Map<String, DeviceState> = emptyMap(),
)

class HonViewModel(application: Application) : AndroidViewModel(application) {

    private val store = CredentialStore(application)
    private val cache = AppCache(application)
    private var api: HonApi? = null

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private val commandMutex = Mutex()
    private val temperatureJobs = mutableMapOf<String, Job>()
    /** Until when cloud state is ignored after a command: the cloud reports the old state for a few seconds. */
    private val holdUntil = mutableMapOf<String, Long>()
    private val realtimeRefreshJobs = mutableMapOf<String, Job>()
    /** When the appliance list (names, firmware, added or removed appliances) was last loaded. */
    private var appliancesLoadedAt = 0L

    /** True while the MQTT connection is up; polling is then only a fallback. */
    @Volatile
    private var realtimeConnected = false

    init {
        viewModelScope.launch {
            // Disk, Keystore and the HTTP client are set up off the main thread, in parallel.
            val login = store.startup()
            val saved = login.credentials
            val cached = async { saved?.let { cache.load(it.email) } }
            val api = withContext(Dispatchers.Default) { HonApi(login.mobileId) }.also { this@HonViewModel.api = it }
            api.onSession = { session -> viewModelScope.launch { store.saveSession(session) } }
            if (saved == null) {
                _state.update { it.copy(phase = Phase.LoggedOut) }
                return@launch
            }
            api.useCredentials(saved.email, saved.password, login.session)
            showCached(saved.email, cached.await())
            loadAppliances()
        }
    }

    /**
     * Shows the last known appliances and state at once (marked not fresh), and refreshes the
     * selected air conditioner right away, in parallel with the appliance list.
     */
    private suspend fun showCached(email: String, account: CachedAccount?) {
        val selected = account?.selectedMac?.takeIf { mac -> account.appliances.any { it.macAddress == mac && it.isAirConditioner } }
            ?: account?.appliances?.firstOrNull { it.isAirConditioner }?.macAddress
        val appliance = account?.appliances?.firstOrNull { it.macAddress == selected }
        val cachedDevice = selected?.let { account?.devices?.get(it) }
        val commands = selected?.let { cache.loadCommands(it) }?.takeIf { it.key == appliance?.commandsKey }
        val ac = commands?.let {
            withContext(Dispatchers.Default) { runCatching { AirConditioner(HonCommandSet.parse(it.payload)) }.getOrNull() }
        }
        _state.update {
            it.copy(
                phase = Phase.LoggedIn,
                email = email,
                appliances = account?.appliances.orEmpty(),
                selectedMac = selected,
                devices = if (appliance != null && ac != null && cachedDevice != null) {
                    mapOf(
                        appliance.macAddress to DeviceState(
                            appliance = appliance,
                            ac = ac,
                            state = cachedDevice.state,
                            connected = cachedDevice.connected,
                            loading = false,
                            fresh = false,
                        )
                    )
                } else emptyMap(),
            )
        }
        if (appliance != null) loadDevice(appliance.macAddress)
    }

    // --- Account ----------------------------------------------------------------------------------

    fun login(email: String, password: String) {
        val api = api ?: return
        if (_state.value.loginBusy) return
        val trimmed = email.trim()
        if (trimmed.isEmpty() || password.isEmpty()) {
            _state.update { it.copy(loginError = UiMessage(R.string.error_missing_credentials)) }
            return
        }
        _state.update { it.copy(loginBusy = true, loginError = null) }
        viewModelScope.launch {
            try {
                api.login(trimmed, password)
                store.save(Credentials(trimmed, password))
                cache.clear()
                _state.update {
                    it.copy(phase = Phase.LoggedIn, loginBusy = false, email = trimmed, appliances = emptyList())
                }
                loadAppliances()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loginBusy = false, loginError = e.toUiMessage()) }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            temperatureJobs.values.forEach { it.cancel() }
            temperatureJobs.clear()
            holdUntil.clear()
            api?.logout()
            store.clear()
            cache.clear()
            _state.value = AppState(phase = Phase.LoggedOut)
        }
    }

    // --- Appliances -------------------------------------------------------------------------------

    fun loadAppliances() {
        val api = api ?: return
        if (_state.value.appliancesLoading) return
        _state.update { it.copy(appliancesLoading = true, appliancesError = null) }
        viewModelScope.launch {
            try {
                val appliances = api.appliances()
                appliancesLoadedAt = System.currentTimeMillis()
                val previous = _state.value.appliances.associateBy { it.macAddress }
                _state.update { s ->
                    s.copy(
                        appliances = appliances,
                        appliancesLoading = false,
                        appliancesError = null,
                        devices = s.devices.filterKeys { mac -> appliances.any { it.macAddress == mac } },
                    )
                }
                // The Control tab always shows an air conditioner: keep the choice, or take the first.
                val acs = appliances.filter { it.isAirConditioner }
                val selected = _state.value.selectedMac
                when {
                    acs.isEmpty() -> _state.update { it.copy(selectedMac = null) }
                    acs.none { it.macAddress == selected } -> select(acs.first().macAddress)
                    else -> select(selected)
                }
                // Firmware or model changed since the cache: its commands may differ.
                for (appliance in acs) {
                    val old = previous[appliance.macAddress] ?: continue
                    if (old.commandsKey != appliance.commandsKey && _state.value.devices[appliance.macAddress]?.ac != null) {
                        loadDevice(appliance.macAddress)
                    } else {
                        updateDevice(appliance.macAddress) { it?.copy(appliance = appliance) }
                    }
                }
                val email = _state.value.email
                cache.update(email) { c ->
                    c.copy(appliances = appliances, devices = c.devices.filterKeys { mac -> appliances.any { it.macAddress == mac } })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HonAuthException) {
                // Password changed or account gone: sign in again.
                store.clear()
                cache.clear()
                api.logout()
                _state.value = AppState(phase = Phase.LoggedOut, loginError = e.toUiMessage())
            } catch (e: Exception) {
                _state.update { it.copy(appliancesLoading = false, appliancesError = e.toUiMessage()) }
            }
        }
    }

    fun select(mac: String?) {
        _state.update { it.copy(selectedMac = mac) }
        val email = _state.value.email
        viewModelScope.launch { cache.update(email) { it.copy(selectedMac = mac) } }
        if (mac != null) {
            val device = _state.value.devices[mac]
            if (device == null || (device.ac == null && !device.loading)) loadDevice(mac)
        }
    }

    /**
     * Renames the appliance in the hOn cloud. [onResult] gets null on success, or the reason it failed
     * (the dialog stays open and shows it).
     */
    fun rename(mac: String, name: String, onResult: (UiMessage?) -> Unit) {
        val api = api ?: return
        val appliances = _state.value.appliances
        val appliance = appliances.firstOrNull { it.macAddress == mac } ?: return
        val trimmed = name.trim()
        if (trimmed == appliance.nickName) return onResult(null)
        val others = appliances.filter { it.macAddress != mac }.map { it.displayName }
        validateNickName(trimmed, others)?.let { return onResult(it.toUiMessage()) }
        viewModelScope.launch {
            try {
                api.rename(appliance, trimmed)
                _state.update { s ->
                    s.copy(
                        appliances = s.appliances.map { if (it.macAddress == mac) it.copy(nickName = trimmed) else it },
                        devices = s.devices[mac]?.let { d ->
                            s.devices + (mac to d.copy(appliance = d.appliance.copy(nickName = trimmed)))
                        } ?: s.devices,
                    )
                }
                onResult(null)
                _messages.send(UiMessage(R.string.rename_done))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onResult(e.toUiMessage())
            }
        }
    }

    fun loadDevice(mac: String) {
        val api = api ?: return
        val appliance = _state.value.appliances.firstOrNull { it.macAddress == mac } ?: return
        val existing = _state.value.devices[mac]
        // Shown from the cache: keep it on screen while refreshing.
        val keepShown = existing?.ac != null
        updateDevice(mac) { (it ?: DeviceState(appliance)).copy(loading = !keepShown, error = null) }
        viewModelScope.launch {
            try {
                coroutineScope {
                    // Commands and state don't depend on each other: ask for both at once.
                    val context = async { api.context(appliance) }
                    val ac = existing?.ac?.takeIf { existing.appliance.commandsKey == appliance.commandsKey }
                        ?: loadCommands(api, appliance)
                    val ctx = context.await()
                    updateDevice(mac) {
                        (it ?: DeviceState(appliance)).copy(
                            appliance = appliance,
                            ac = ac,
                            state = ctx.parameters,
                            connected = ctx.connected,
                            loading = false,
                            fresh = true,
                        )
                    }
                    saveState(mac, ctx.parameters, ctx.connected)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateDevice(mac) {
                    val d = it ?: DeviceState(appliance)
                    // With cached data on screen a failed refresh is only a message, not an error screen.
                    if (d.ac != null) d.copy(loading = false) else d.copy(loading = false, error = e.toUiMessage())
                }
                if (keepShown) _messages.trySend(e.toUiMessage())
            }
        }
    }

    /** The appliance's commands: from the disk cache while its firmware is the same, else from the cloud. */
    private suspend fun loadCommands(api: HonApi, appliance: Appliance): AirConditioner {
        val mac = appliance.macAddress
        val cached = cache.loadCommands(mac)?.takeIf {
            it.key == appliance.commandsKey && System.currentTimeMillis() - it.savedAt < COMMANDS_CACHE_MS
        }
        val payload = cached?.payload ?: api.commandsPayload(appliance)
        val ac = withContext(Dispatchers.Default) { AirConditioner(HonCommandSet.parse(payload)) }
        if (ac.commands.settings == null && ac.modes.isEmpty()) {
            throw HonApiException("This appliance has no air conditioner controls")
        }
        if (cached == null) {
            viewModelScope.launch { cache.saveCommands(mac, CachedCommands(appliance.commandsKey, System.currentTimeMillis(), payload)) }
        }
        return ac
    }

    private fun saveState(mac: String, state: Map<String, String>, connected: Boolean) {
        val email = _state.value.email
        viewModelScope.launch {
            cache.update(email) { it.copy(devices = it.devices + (mac to CachedDevice(state, connected))) }
        }
    }

    /**
     * While the app is visible: reloads what live updates don't carry, so changes made elsewhere
     * (e.g. a rename or a schedule in the hOn app, a new firmware) show up without a restart.
     * Call from a lifecycle-aware scope; it runs at once when the app comes back to the foreground.
     */
    suspend fun keepFresh() {
        while (true) {
            if (System.currentTimeMillis() - appliancesLoadedAt > MIN_RELOAD_MS) {
                loadAppliances()
                _state.value.selectedMac?.let { refreshExtras(it) }
            }
            delay(BACKGROUND_RELOAD_MS)
        }
    }

    /** The refresh button: the state, the appliance list, schedules and firmware. */
    fun refreshAll(mac: String) {
        loadDevice(mac)
        loadAppliances()
        refreshExtras(mac)
    }

    /** Reloads schedules and firmware campaigns that were loaded before (others load when shown). */
    private fun refreshExtras(mac: String) {
        val device = _state.value.devices[mac] ?: return
        if (device.schedules.value != null) loadSchedules(mac)
        if (device.firmware.value != null) loadFirmware(mac, quiet = true)
    }

    /** Polls the appliance state while the caller is active (call from a lifecycle-aware scope). */
    suspend fun pollDevice(mac: String) {
        while (true) {
            delay(if (realtimeConnected) POLL_INTERVAL_LIVE_MS else POLL_INTERVAL_MS)
            refreshDevice(mac)
        }
    }

    /**
     * Listens to live changes (e.g. the AC turned on with its remote) while the caller is active,
     * reconnecting with a backoff. Call from a lifecycle-aware scope, so it stops in the background.
     */
    suspend fun listenRealtime() {
        _state.map { s -> s.appliances.takeIf { s.phase == Phase.LoggedIn }.orEmpty() }
            // Reconnect only when the subscriptions change: not when an appliance gets renamed.
            .distinctUntilChangedBy { list -> list.map { it.macAddress to it.topics } }
            .collectLatest { appliances ->
                if (appliances.isEmpty()) return@collectLatest
                var backoff = REALTIME_RETRY_MIN_MS
                while (true) {
                    val api = api ?: return@collectLatest
                    val started = System.currentTimeMillis()
                    try {
                        api.realtime(appliances, onConnected = {
                            realtimeConnected = true
                            Log.d(TAG, "Live updates connected")
                        }).collect(::onRealtime)
                    } catch (e: CancellationException) {
                        realtimeConnected = false
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Live updates stopped: ${e.message}")
                    }
                    realtimeConnected = false
                    if (System.currentTimeMillis() - started > REALTIME_STABLE_MS) backoff = REALTIME_RETRY_MIN_MS
                    delay(backoff)
                    backoff = (backoff * 2).coerceAtMost(REALTIME_RETRY_MAX_MS)
                }
            }
    }

    private fun onRealtime(event: RealtimeEvent) {
        val mac = event.mac
        val device = _state.value.devices[mac] ?: return
        val holding = System.currentTimeMillis() < (holdUntil[mac] ?: 0)
        when (event) {
            is RealtimeEvent.Presence -> updateDevice(mac) { it?.copy(connected = event.connected) }
            is RealtimeEvent.Status -> if (!holding && event.parameters.isNotEmpty()) {
                // Right after our own command its echo could be older than the optimistic state.
                updateDevice(mac) { it?.copy(state = it.state + event.parameters, connected = true) }
            }
        }
        // A status message may carry only the changed values: read the whole state shortly after.
        if (device.ac != null) {
            realtimeRefreshJobs[mac]?.cancel()
            realtimeRefreshJobs[mac] = viewModelScope.launch {
                delay(REALTIME_REFRESH_DELAY_MS)
                refreshDevice(mac)
            }
        }
    }

    suspend fun refreshDevice(mac: String) {
        val api = api ?: return
        val device = _state.value.devices[mac] ?: return
        if (device.ac == null) return
        if (System.currentTimeMillis() < (holdUntil[mac] ?: 0)) return
        try {
            val context = api.context(device.appliance)
            if (System.currentTimeMillis() < (holdUntil[mac] ?: 0)) return
            updateDevice(mac) { it?.copy(state = context.parameters, connected = context.connected, error = null, fresh = true) }
            saveState(mac, context.parameters, context.connected)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the last known state; the next poll retries.
        }
    }

    // --- Commands -----------------------------------------------------------------------------

    fun setTemperature(mac: String, value: Double) {
        val device = _state.value.devices[mac] ?: return
        val range = device.ac?.temperatureRange ?: return
        val snapped = range.snap(value)
        updateDevice(mac) { it?.copy(pendingTemperature = snapped) }
        temperatureJobs[mac]?.cancel()
        temperatureJobs[mac] = viewModelScope.launch {
            delay(TEMPERATURE_DEBOUNCE_MS)
            send(mac) { ac, _ -> ac.temperaturePlan(snapped) }
            updateDevice(mac) { if (it?.pendingTemperature == snapped) it.copy(pendingTemperature = null) else it }
        }
    }

    /** Drops a temperature change that was not sent yet (e.g. when turning off). */
    fun cancelPendingTemperature(mac: String) {
        temperatureJobs.remove(mac)?.cancel()
        updateDevice(mac) { it?.copy(pendingTemperature = null) }
    }

    fun command(mac: String, plan: (AirConditioner, Map<String, String>) -> CommandPlan?) {
        viewModelScope.launch { send(mac, plan) }
    }

    private suspend fun send(mac: String, planFor: (AirConditioner, Map<String, String>) -> CommandPlan?) {
        val api = api ?: return
        commandMutex.withLock {
            // A command is built from the current state: never from a stale copy from the disk.
            if (_state.value.devices[mac]?.fresh == false) {
                val appliance = _state.value.devices[mac]?.appliance ?: return
                val context = try {
                    api.context(appliance)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _messages.trySend(e.toUiMessage())
                    return
                }
                updateDevice(mac) { it?.copy(state = context.parameters, connected = context.connected, fresh = true) }
            }
            val device = _state.value.devices[mac] ?: return
            val ac = device.ac ?: return
            val plan = planFor(ac, device.state) ?: run {
                _messages.trySend(UiMessage(R.string.error_not_supported))
                return
            }
            val previous = device.state
            val parameters = try {
                plan.command.buildParameters(previous, plan.overrides)
            } catch (_: IllegalArgumentException) {
                _messages.trySend(UiMessage(R.string.error_not_supported))
                return
            }
            // Optimistic update: show the new state right away.
            val sent = parameters.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()
            holdUntil[mac] = System.currentTimeMillis() + HOLD_AFTER_COMMAND_MS
            updateDevice(mac) { it?.copy(state = previous + sent, sending = true) }
            try {
                api.send(device.appliance, ac.commands, plan.command, parameters)
                updateDevice(mac) { it?.copy(sending = false) }
            } catch (e: CancellationException) {
                updateDevice(mac) { it?.copy(state = previous, sending = false) }
                throw e
            } catch (e: Exception) {
                holdUntil.remove(mac)
                updateDevice(mac) { it?.copy(state = previous, sending = false) }
                _messages.trySend(e.toUiMessage())
                return
            }
        }
        viewModelScope.launch {
            delay(HOLD_AFTER_COMMAND_MS + 500)
            refreshDevice(mac)
        }
    }

    // --- Self-clean -------------------------------------------------------------------------------

    fun startSelfClean(mac: String, kind: SelfClean) {
        cancelPendingTemperature(mac)
        command(mac) { ac, _ -> ac.selfCleanPlan(kind) }
    }

    // --- Schedules ------------------------------------------------------------------------------

    fun loadSchedules(mac: String) {
        val api = api ?: return
        val device = _state.value.devices[mac] ?: return
        if (device.schedules.loading) return
        updateDevice(mac) { it?.copy(schedules = it.schedules.copy(loading = true, error = null)) }
        viewModelScope.launch {
            try {
                val raw = api.schedulesRaw(device.appliance)
                if (debuggable) Log.d(TAG, "Schedules: $raw")
                val schedules = AcSchedule.parseList(raw["payload"]).filterNot { it.maintenance }
                updateDevice(mac) { it?.copy(schedules = Loadable(schedules)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateDevice(mac) { it?.copy(schedules = it.schedules.copy(loading = false, error = e.toUiMessage())) }
            }
        }
    }

    /** Creates a schedule; [onResult] gets null on success, or the reason it failed. */
    fun createSchedule(mac: String, draft: ScheduleDraft, onResult: (UiMessage?) -> Unit) {
        val api = api ?: return
        val device = _state.value.devices[mac] ?: return
        val ac = device.ac ?: return
        val start = ac.scheduleProgram(draft.mode) ?: return onResult(UiMessage(R.string.error_not_supported))
        val stop = ac.commands.stop
        val parameters = try {
            val overrides = buildMap {
                put(AirConditioner.ON_OFF, "1")
                draft.temperature?.let { t -> ac.temperatureRange?.let { put(AirConditioner.TEMP, RangeParameter.format(it.snap(t))) } }
            }
            start.buildParameters(device.state, start.applicable(overrides))
        } catch (_: IllegalArgumentException) {
            return onResult(UiMessage(R.string.error_not_supported))
        }
        val stopParameters = stop?.let { it.buildParameters(device.state, it.applicable(mapOf(AirConditioner.ON_OFF to "0"))) }
        if (draft.end != null && stop == null) return onResult(UiMessage(R.string.error_not_supported))
        viewModelScope.launch {
            try {
                api.createSchedule(device.appliance, ac.commands, draft, start, parameters, stop, stopParameters)
                onResult(null)
                _messages.send(UiMessage(R.string.schedule_created))
                loadSchedules(mac)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onResult(e.toUiMessage())
            }
        }
    }

    fun setScheduleActive(mac: String, schedule: AcSchedule, active: Boolean) {
        val api = api ?: return
        val device = _state.value.devices[mac] ?: return
        fun mark(value: Boolean) = updateDevice(mac) { d ->
            d?.copy(schedules = d.schedules.copy(value = d.schedules.value?.map { if (it.id == schedule.id) it.copy(active = value) else it }))
        }
        mark(active)
        viewModelScope.launch {
            try {
                api.setScheduleActive(device.appliance, schedule, active)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mark(!active)
                _messages.send(e.toUiMessage())
            }
        }
    }

    fun deleteSchedule(mac: String, schedule: AcSchedule) {
        val api = api ?: return
        val device = _state.value.devices[mac] ?: return
        val before = device.schedules.value
        updateDevice(mac) { d -> d?.copy(schedules = d.schedules.copy(value = d.schedules.value?.filter { it.id != schedule.id })) }
        viewModelScope.launch {
            try {
                api.deleteSchedule(device.appliance, schedule)
                _messages.send(UiMessage(R.string.schedule_deleted))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateDevice(mac) { d -> d?.copy(schedules = d.schedules.copy(value = before)) }
                _messages.send(e.toUiMessage())
            }
        }
    }

    // --- Firmware -------------------------------------------------------------------------------

    /** [quiet]: a background refresh keeps the current list on screen instead of showing a spinner. */
    fun loadFirmware(mac: String, quiet: Boolean = false) {
        val api = api ?: return
        val device = _state.value.devices[mac] ?: _state.value.appliances.firstOrNull { it.macAddress == mac }
            ?.let { DeviceState(it, loading = false).also { d -> updateDevice(mac) { it ?: d } } } ?: return
        if (device.firmware.loading) return
        updateDevice(mac) { it?.copy(firmware = it.firmware.copy(loading = !quiet || it.firmware.value == null, error = null)) }
        viewModelScope.launch {
            try {
                val campaigns = api.firmwareCampaigns(device.appliance)
                if (debuggable) Log.d(TAG, "Firmware campaigns: $campaigns")
                updateDevice(mac) { it?.copy(firmware = Loadable(campaigns)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateDevice(mac) { it?.copy(firmware = it.firmware.copy(loading = false, error = e.toUiMessage())) }
            }
        }
    }

    fun updateFirmware(mac: String, campaign: OtaCampaign) {
        val api = api ?: return
        val device = _state.value.devices[mac] ?: return
        fun mark(c: OtaCampaign) = updateDevice(mac) { d ->
            d?.copy(firmware = d.firmware.copy(value = d.firmware.value?.map { if (it.jobId == campaign.jobId) c else it }))
        }
        mark(campaign.copy(state = "QUEUED"))
        viewModelScope.launch {
            try {
                api.updateFirmware(device.appliance, campaign)
                _messages.send(UiMessage(R.string.firmware_update_started))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mark(campaign)
                _messages.send(e.toUiMessage())
            }
        }
    }

    private val debuggable: Boolean
        get() = (getApplication<Application>().applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private fun updateDevice(mac: String, transform: (DeviceState?) -> DeviceState?) {
        _state.update { s ->
            val updated = transform(s.devices[mac])
            s.copy(devices = if (updated == null) s.devices - mac else s.devices + (mac to updated))
        }
    }

    private fun NickNameError.toUiMessage(): UiMessage = when (this) {
        NickNameError.TooShort -> UiMessage(R.string.rename_too_short)
        NickNameError.SpecialCharacters -> UiMessage(R.string.rename_special_characters)
        NickNameError.Duplicate -> UiMessage(R.string.rename_duplicate)
    }

    private fun Exception.toUiMessage(): UiMessage = when (this) {
        is HonAuthException -> UiMessage(R.string.error_auth, message)
        is HonApiException -> UiMessage(R.string.error_api, message)
        is IOException -> UiMessage(R.string.error_network)
        else -> UiMessage(R.string.error_unknown, message)
    }

    private companion object {
        const val TAG = "HonViewModel"
        const val POLL_INTERVAL_MS = 15_000L
        const val POLL_INTERVAL_LIVE_MS = 60_000L
        const val REALTIME_REFRESH_DELAY_MS = 1_500L
        const val REALTIME_RETRY_MIN_MS = 5_000L
        const val REALTIME_RETRY_MAX_MS = 120_000L
        const val REALTIME_STABLE_MS = 60_000L
        const val HOLD_AFTER_COMMAND_MS = 8_000L
        const val TEMPERATURE_DEBOUNCE_MS = 700L
        /** Background reload of the appliance list, schedules and firmware while visible. */
        const val BACKGROUND_RELOAD_MS = 5 * 60_000L
        /** Don't reload sooner than this when the app comes back to the foreground. */
        const val MIN_RELOAD_MS = 30_000L
        /** Commands are refetched at least this often, even with the same firmware. */
        const val COMMANDS_CACHE_MS = 7L * 24 * 60 * 60 * 1000
    }
}
