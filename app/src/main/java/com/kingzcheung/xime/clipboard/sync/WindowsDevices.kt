package com.kingzcheung.xime.clipboard.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.SystemClock
import com.kingzcheung.xime.plugin.SecureValueCipher
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.util.FileLogger
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Native discovery and credentials; transport uses the existing clipboard session scheduler.
 * Several computers (or other CyIME devices) can be saved. A copy is pushed to all of them, and
 * each of them pushes to this device (it registers itself with them), so nothing polls: devices
 * only check in once after the screen comes on or the network changes (用户 11-02 选的做法 A).
 * The one shown as connected is the active one; an older computer that cannot push still gets
 * the old 2-second polling while the keyboard is shown.
 */
object WindowsDevices {
    /** Upper bound on saved devices: home, office, laptop, tablet… */
    const val MAX_SAVED = 8
    const val ID = "builtin.windows.secure"
    private const val TAG = "WindowsDevices"
    private lateinit var context: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _nearby = MutableStateFlow<List<WindowsPeer>>(emptyList())
    val nearby = _nearby.asStateFlow()
    private val _status = MutableStateFlow(SyncStatus(SyncStatus.Kind.SEARCHING))
    val status = _status.asStateFlow()
    private val _failureHint = MutableStateFlow<LanSyncHint?>(null)
    val failureHint = _failureHint.asStateFlow()
    /** The saved device the transport currently talks to. Non-null whenever anything is saved. */
    private val _paired = MutableStateFlow<WindowsPeer?>(null)
    val paired = _paired.asStateFlow()
    /** Every saved device, most recently connected first. */
    private val _saved = MutableStateFlow<List<WindowsPeer>>(emptyList())
    val saved = _saved.asStateFlow()
    /** Saved device id → whether its last connection check succeeded. */
    private val _reachable = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val reachable = _reachable.asStateFlow()
    private val nearbyPairing = WindowsNearbyPairing(scope,
        makeRequest = { proof -> request(UUID.randomUUID().toString(), proof) },
        exchange = { peer, body -> withContext(Dispatchers.IO) { WindowsSecureTransport.request(peer, "/api/pair/nearby", body) } },
        commit = ::commitPairing, status = { _status.value = it }, now = SystemClock::elapsedRealtime)
    val confirmation = nearbyPairing.confirmation
    val transport = WindowsSecureTransport({ _paired.value }, { _saved.value },
        onUnreachable = { scope.launch { discoverBriefly() } })
    /** Saved device id → whether it pushes to this device (false = an older one that must be polled). */
    private val pushReady = mutableMapOf<String, Boolean>()
    private val _needsPolling = MutableStateFlow(false)
    /** Some saved device cannot push to this one, so the keyboard keeps polling it as before. */
    val needsPolling = _needsPolling.asStateFlow()
    /** 亮屏或网络变化后，第一次打开键盘时报到一次。 */
    private var catchUpDue = true
    /** Set by the clipboard bridge: pull once now (the network changed while the keyboard is shown). */
    var onCatchUp: (() -> Unit)? = null
    private var briefDiscovery: Job? = null
    private var listener: NsdManager.DiscoveryListener? = null
    private var resolver: Job? = null
    private var pairing: Job? = null
    private var persisted: List<WindowsPeer>? = null
    private var activeFailures = 0
    private var settingsUsers = 0
    /** 键盘正在显示。收起后不在后台找电脑、查连接。 */
    private var keyboardShown = false
    private var monitor: Job? = null
    private val reconnect = Channel<Unit>(Channel.CONFLATED)
    private var retryDiscovery: Job? = null
    private var discoveryFailures = 0
    private var generation = 0L
    private val isPairing get() = pairing?.isActive == true || confirmation.value != null
    private val prefs get() = context.getSharedPreferences("windows_device_pairing", Context.MODE_PRIVATE)

    fun initialize(value: Context) {
        if (::context.isInitialized) return
        context = value.applicationContext
        DeviceHost.initialize(context)
        try {
            val list = prefs.getString("peers", null)?.let { stored ->
                val array = JSONArray(requireNotNull(SecureValueCipher.decrypt(stored)))
                (0 until array.length()).map { peerFrom(array.getJSONObject(it)) }
            } ?: prefs.getString("peer", null)?.let { legacy ->
                // Single-computer pairing from before multi-device support.
                listOf(peerFrom(JSONObject(requireNotNull(SecureValueCipher.decrypt(legacy)))))
            } ?: emptyList()
            _saved.value = list.distinctBy { it.id }.take(MAX_SAVED)
            _paired.value = _saved.value.firstOrNull()
            persisted = _saved.value
            _status.value = if (_saved.value.size > 1) SyncStatus(SyncStatus.Kind.PAIRED_MANY, _saved.value.size.toString())
                else _saved.value.firstOrNull()?.let { SyncStatus(SyncStatus.Kind.PAIRED, it.name) } ?: _status.value
        } catch (_: Exception) { _status.value = SyncStatus(SyncStatus.Kind.CREDENTIALS_UNREADABLE) }
        // 只记一个“该报到了”，不连网：等键盘弹出时再连。
        runCatching {
            ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) { catchUpDue = true }
            }, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        runCatching {
            context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { scope.launch { networkChanged() } }
            })
        }
    }
    private fun networkChanged() {
        catchUpDue = true
        if (!DeviceHost.ensureListening()) DeviceHost.probe()
        if (!keyboardShown) return
        catchUpDue = false
        startMonitor(); reconnect.trySend(Unit); onCatchUp?.invoke()
    }
    private fun peerFrom(json: JSONObject) = WindowsPeer(json.getString("id"), json.getString("name"),
        WindowsPairingProtocol.localOrigin(json.getString("origin")),
        WindowsPairingProtocol.fingerprint(json.getString("fingerprint")), json.getString("token"), json.optString("client_id"))
    /** Replace one saved record in place (address refresh or rename) without changing trust. */
    private fun updateSaved(peer: WindowsPeer) {
        _saved.value = _saved.value.map { if (it.id == peer.id) peer else it }
        if (_paired.value?.id == peer.id) _paired.value = peer
    }

    /** Settings page: look for nearby devices and check the saved ones now. */
    fun start() { startDiscovery(); startMonitor(); reconnect.trySend(Unit) }

    /** mDNS runs only on the settings page, or for 10 s after a saved device stopped answering. */
    private fun discoverBriefly() {
        if (!::context.isInitialized || listener != null) return
        startDiscovery()
        briefDiscovery?.cancel()
        briefDiscovery = scope.launch { delay(10_000); if (settingsUsers == 0) stopDiscovery() }
    }

    private fun startDiscovery() {
        if (listener != null) return
        val epoch = ++generation
        val nsd = context.getSystemService(NsdManager::class.java)
        val queue = Channel<NsdServiceInfo>(32)
        resolver = scope.launch {
            for (service in queue) {
                val result = withTimeoutOrNull(5000) {
                    suspendCancellableCoroutine<NsdServiceInfo?> { continuation ->
                        nsd.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, code: Int) { if (continuation.isActive) continuation.resume(null) }
                            override fun onServiceResolved(info: NsdServiceInfo) { if (continuation.isActive) continuation.resume(info) }
                        })
                    }
                }
                if (epoch != generation) break
                if (result == null) {
                    if (!isPairing && _paired.value == null)
                        _status.value = SyncStatus(SyncStatus.Kind.ADDRESS_UNRESOLVED)
                    continue
                }
                runCatching {
                    fun attr(key: String) = result.attributes[key]?.toString(Charsets.UTF_8).orEmpty()
                    val kind = attr("kind")
                    if (attr("v") != "2" || (kind != "windows" && kind != "android")) return@runCatching
                    val id = UUID.fromString(attr("id")).toString()
                    val address = result.host?.hostAddress ?: return@runCatching
                    val host = if (address.contains(':')) "[$address]" else address
                    val origin = WindowsPairingProtocol.localOrigin("https://$host:${result.port}")
                    val known = _saved.value.firstOrNull { it.id == id }
                    if (known != null) {
                        // Discovery only supplies an address. Keep the previously trusted pin/token.
                        val moved = known.copy(origin = origin)
                        updateSaved(moved)
                        val active = _paired.value
                        if (active?.id == id || activeFailures > 0) {
                            // The active device is unreachable: a saved one announcing itself here takes over.
                            if (active?.id != id) { _paired.value = moved; activeFailures = 0 }
                            _status.value = SyncStatus(SyncStatus.Kind.CONNECTING, known.name)
                            reconnect.trySend(Unit)
                        }
                    }
                    // Other CyIME phones/tablets pair only by scanning their QR code.
                    if (kind == "android") return@runCatching
                    val pin = attr("fp").ifEmpty { known?.fingerprint.orEmpty() }
                    val peer = WindowsPeer(id, attr("name").filterNot { it.isISOControl() }.take(64), origin, WindowsPairingProtocol.fingerprint(pin))
                    _nearby.value = (_nearby.value.filterNot { it.id == id } + peer).take(16)
                    // An unauthenticated discovery announcement never starts or approves pairing.
                }
            }
        }
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) {
                scope.launch { if (epoch == generation) discoveryFailed(SyncStatus(SyncStatus.Kind.DISCOVERY_FAILED, code.toString())) }
            }
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) { queue.trySend(info) }
            override fun onServiceLost(info: NsdServiceInfo) {
                val id = info.serviceName.removePrefix("CyIME-").replace("-", "")
                scope.launch { if(epoch == generation) _nearby.value = _nearby.value.filterNot { it.id.replace("-", "") == id } }
            }
        }
        listener = discovery
        try { nsd.discoverServices("_cyime-clip._tcp.", NsdManager.PROTOCOL_DNS_SD, discovery) }
        catch (_: Exception) { discoveryFailed(SyncStatus(SyncStatus.Kind.DISCOVERY_START_FAILED)); return }
    }

    /**
     * Checks the saved devices when woken (settings opened, check-in after screen-on or a network
     * change, a device picked). No timer runs while things work; a failed check is retried after
     * 30 s, 2 min and 10 min, then waits for the next event.
     */
    private fun startMonitor() {
        if (monitor?.isActive == true) return
        monitor = scope.launch {
            var failures = 0
            while (isActive) {
                val wait = if (failures == 0) null else CHECK_RETRIES.getOrNull(failures - 1)
                if (wait == null) reconnect.receive() else withTimeoutOrNull(wait) { reconnect.receive() }
                checkOthers()
                val peer = _paired.value
                if (peer != null) {
                    val failure = transport.testConnection()
                    if (_paired.value == peer) {
                        failures = if (failure == null) 0 else failures + 1
                        activeFailures = failures
                        _reachable.value = _reachable.value + (peer.id to (failure == null))
                        if (failure == null) {
                            discoveryFailures = 0
                            _failureHint.value = null
                        } else {
                            _failureHint.value = transport.lastDiagnosis?.hint
                            FileLogger.w(TAG, "check-in failed: ${transport.lastDiagnosis?.summary.orEmpty()}")
                        }
                        _status.value = if (failure == null) when {
                            !transport.sendAllowed && !transport.receiveAllowed -> SyncStatus(SyncStatus.Kind.CONNECTED_PAUSED, peer.name)
                            !transport.sendAllowed -> SyncStatus(SyncStatus.Kind.CONNECTED_COMPUTER_ONLY, peer.name)
                            !transport.receiveAllowed -> SyncStatus(SyncStatus.Kind.CONNECTED_PHONE_ONLY, peer.name)
                            else -> SyncStatus(SyncStatus.Kind.CONNECTED, peer.name)
                        } else SyncStatus(SyncStatus.Kind.NOT_CONNECTED, peer.name)
                        if (failure == null) runCatching { markConnected(peer) }.onFailure {
                            _status.value = SyncStatus(SyncStatus.Kind.CONNECTED_SAVE_FAILED, peer.name)
                        }
                        if (failure == null) evaluate(peer, transport.lastStatus(peer)) else discoverBriefly()
                        // On another network the active device is gone: try the other saved ones.
                        if (failure != null) switchToReachable(peer)?.let { other ->
                            failures = 0; activeFailures = 0
                            _failureHint.value = null
                            _status.value = SyncStatus(SyncStatus.Kind.SWITCHED, peer.name, other.name)
                            reconnect.trySend(Unit)
                        }
                    }
                } else if (_nearby.value.isEmpty() && !isPairing) {
                    _status.value = SyncStatus(SyncStatus.Kind.SEARCHING_HINT)
                }
                if (failures > CHECK_RETRIES.size) failures = 0 // Gave up: wait for the next event.
            }
        }
    }

    /** The saved devices other than the active one: are they there, and do they push to this one. */
    private suspend fun checkOthers() {
        val active = _paired.value?.id
        val others = _saved.value.filter { it.id != active }
        if (others.isEmpty()) return
        val results = coroutineScope { others.map { peer -> async { peer to transport.status(peer) } }.awaitAll() }
        for ((peer, status) in results) {
            _reachable.value = _reachable.value + (peer.id to (status != null))
            if (status != null) evaluate(peer, status)
        }
        runCatching { persist(_saved.value) } // Keep addresses found by discovery.
    }

    /** Make sure [peer] pushes to this device; an older one that cannot is polled instead. */
    private suspend fun evaluate(peer: WindowsPeer, status: JSONObject?) {
        if (status == null) return
        val ready = status.optBoolean("push") && registerIfNeeded(peer, status) && !status.optBoolean("push_failed")
        pushReady[peer.id] = ready
        updatePolling()
    }

    private fun updatePolling() {
        _needsPolling.value = _saved.value.any { pushReady[it.id] == false }
    }

    /**
     * Tells [peer] where this device listens and gives it a key for this device, so it can push here
     * (`POST /api/peer`). Sent again only when what it holds no longer matches.
     */
    private suspend fun registerIfNeeded(peer: WindowsPeer, status: JSONObject): Boolean {
        val (port, pin) = DeviceHost.receiver() ?: return false
        if (status.optString("push_pin") == pin && status.optInt("push_port") == port) return true
        val token = DeviceHost.grantFor(peer.id, peer.name) ?: return false
        val body = JSONObject().put("v", 2).put("id", DeviceHost.hostId()).put("client_id", clientId())
            .put("name", DeviceHost.deviceName()).put("port", port).put("fingerprint", pin).put("token", token)
        return transport.register(peer, body)
    }

    /**
     * A device that paired with this one (scanned its code) asks to be pushed to as well. Only a new
     * device or the same one at a new address is accepted; a saved device's key is never replaced
     * by someone else's.
     */
    fun addRegisteredPeer(peer: WindowsPeer): Boolean {
        val known = _saved.value.firstOrNull { it.id == peer.id }
        if (known != null && known.fingerprint != peer.fingerprint) return false
        if (known != null && known.clientId.isNotEmpty() && known.clientId != peer.clientId) return false
        if (known == null && _saved.value.size >= MAX_SAVED) return false
        val updated = if (known == null) _saved.value + peer
            else _saved.value.map { if (it.id == peer.id) it.copy(origin = peer.origin, token = peer.token, clientId = it.clientId.ifEmpty { peer.clientId }) else it }
        persist(updated)
        _saved.value = updated
        if (_paired.value == null || _paired.value?.id == peer.id) _paired.value = updated.first { it.id == peer.id }
        pushReady.remove(peer.id)
        updatePolling()
        return true
    }

    /**
     * A device both trust (usually the computer) introduced [peer], so this one need not scan its
     * code. Already saved: kept as it is. The next check-in registers this device with it.
     */
    fun addIntroducedPeer(peer: WindowsPeer): Boolean {
        val known = _saved.value.firstOrNull { it.id == peer.id }
        if (known != null) return known.fingerprint == peer.fingerprint
        if (_saved.value.size >= MAX_SAVED) return false
        val updated = _saved.value + peer
        persist(updated)
        _saved.value = updated
        if (_paired.value == null) _paired.value = peer
        catchUpDue = true
        if (keyboardShown) { catchUpDue = false; reconnect.trySend(Unit) }
        return true
    }

    /** The saved device that registered itself here under the grant of [clientId]. */
    fun registeredBy(clientId: String): WindowsPeer? = _saved.value.firstOrNull { it.clientId == clientId }

    /** The host list dropped [clientId]: forget the device it had registered here. */
    fun forgetRegistered(clientId: String) {
        _saved.value.filter { it.clientId == clientId }.forEach { forget(it) }
    }

    private val CHECK_RETRIES = longArrayOf(30_000, 120_000, 600_000)

    fun enterSettings() { settingsUsers++; start() }
    fun leaveSettings() {
        settingsUsers = (settingsUsers - 1).coerceAtLeast(0)
        if (settingsUsers == 0) {
            cancelPairing()
            // A still-visible keyboard may keep the paired transport alive,
            // but it doesn't need the settings screen's continuous discovery.
            if (keyboardShown) {
                retryDiscovery?.cancel()
                retryDiscovery = null
                stopDiscovery()
            }
        }
        stopIfUnused()
    }
    fun stopIfUnused() {
        val inUse = keyboardShown && SettingsPreferences.isClipboardSyncEnabled(context) &&
            SettingsPreferences.getClipboardSyncPluginId(context) == ID
        if (settingsUsers == 0 && !inUse) stop()
    }
    fun retryDiscovery() { stop(); _status.value = SyncStatus(SyncStatus.Kind.SEARCHING_AGAIN); start() }
    /**
     * 键盘弹出时不再每次找电脑、查连接：只有亮屏或换网络后的第一次才报到（返回 true，键盘随后拉一次最新）。
     * 旧版电脑不会推送，仍在键盘显示时照旧查询。收起（设置页也没开）就全部停掉。
     */
    fun setKeyboardShown(shown: Boolean): Boolean {
        keyboardShown = shown
        if (!shown) { stopIfUnused(); return false }
        // 本机接收端口不在了就重开，并且报到一次：对方推来的都被拒了，端口也可能换了。
        // 亮屏、换网后的第一次另外敲一下自己的端口：套接字被系统关掉时，等连接的循环未必知道。
        if (DeviceHost.ensureListening()) catchUpDue = true
        else if (catchUpDue) DeviceHost.probe()
        val due = catchUpDue || _needsPolling.value
        catchUpDue = false
        startMonitor()
        if (due) reconnect.trySend(Unit)
        return due
    }
    fun connectNow() { startMonitor(); reconnect.trySend(Unit) }

    internal fun notifyPeerUnreachable() { if (::context.isInitialized) scope.launch { discoverBriefly() } }

    /**
     * The receiving socket died and was opened again: check in with the other devices (re-register
     * if the port changed, fetch what they failed to push meanwhile). Waits for the keyboard if hidden.
     */
    fun listenerReopened() {
        catchUpDue = true
        if (!keyboardShown) return
        catchUpDue = false
        startMonitor(); reconnect.trySend(Unit); onCatchUp?.invoke()
    }
    private fun discoveryFailed(status: SyncStatus) {
        stopDiscovery(); _status.value = status
        val wait = longArrayOf(1000, 3000, 8000, 15000, 30000, 60000)[discoveryFailures.coerceAtMost(5)]
        discoveryFailures++
        retryDiscovery = scope.launch {
            delay(wait)
            if (settingsUsers > 0) startDiscovery()
        }
    }

    private fun stopDiscovery() {
        generation++; briefDiscovery?.cancel(); briefDiscovery = null
        listener?.let { runCatching { context.getSystemService(NsdManager::class.java).stopServiceDiscovery(it) } }
        listener = null; resolver?.cancel(); resolver = null
    }

    fun stop() {
        retryDiscovery?.cancel(); retryDiscovery = null
        stopDiscovery()
        monitor?.cancel(); monitor = null
        cancelPairing(); _nearby.value = emptyList()
    }
    private fun clientId(): String = prefs.getString("client", null) ?: UUID.randomUUID().toString().also {
        check(prefs.edit().putString("client", it).commit())
    }
    private fun request(id: String, secret: String) = JSONObject().put("v", 2).put("pairing_id", id)
        .put("secret", secret).put("client_id", clientId()).put("client_name", Build.MODEL.take(64)).put("client_kind", "android")
    fun requestNearby(peer: WindowsPeer) {
        if (settingsUsers == 0 || _saved.value.any { it.id == peer.id }) return
        cancelPairing()
        nearbyPairing.connect(peer)
    }
    fun cancelPairing() {
        val pending = isPairing
        pairing?.cancel(); pairing = null
        nearbyPairing.cancel()
        if (pending) _status.value = SyncStatus(SyncStatus.Kind.PAIRING_CANCELLED)
    }
    fun pairQr(text: String) {
        cancelPairing()
        pairing = scope.launch {
            var lastOrigin: String? = null
            try {
                val data = WindowsPairingProtocol.offer(text)
                if (data.optLong("expires_at", Long.MAX_VALUE) < System.currentTimeMillis() / 1000 - 10)
                    throw PairProblem(SyncStatus.Kind.QR_EXPIRED)
                // 电脑一答应就作废这台设备原来的凭据，所以存不下的情况要在连电脑之前就拦住。
                if (_saved.value.none { it.id == data.getString("server_id") } && _saved.value.size >= MAX_SAVED)
                    throw PairProblem(SyncStatus.Kind.TOO_MANY_DEVICES, MAX_SAVED.toString())
                _failureHint.value = null
                _status.value = SyncStatus(SyncStatus.Kind.CONNECTING_QR)
                val endpoints = data.getJSONArray("endpoints")
                var failure: Exception? = null
                for (i in 0 until endpoints.length()) {
                    val peer = WindowsPeer(data.getString("server_id"), data.getString("name").take(64), endpoints.getString(i), data.getString("certificate_sha256"))
                    lastOrigin = peer.origin
                    try {
                        val response = withContext(Dispatchers.IO) { WindowsSecureTransport.request(peer, "/api/pair", request(data.getString("pairing_id"), data.getString("secret"))) }
                        if (response.first != 201) throw PairProblem(SyncStatus.Kind.QR_FAILED, response.first.toString())
                        // Scanning the user's computer supplies the pin and secret out of band.
                        commitPairing(WindowsPairingProtocol.received(peer, requireNotNull(response.second)))
                        return@launch
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { failure = e }
                }
                throw requireNotNull(failure)
            } catch (e: CancellationException) { throw e }
            // 扫码同样要手机连进电脑，被防火墙挡住时说一样的原因（#500）。
            catch (e: Exception) {
                FileLogger.w(TAG, "qr pairing failed (${e.javaClass.simpleName})")
                _status.value = when (e) {
                    is PairProblem -> SyncStatus(e.kind, e.arg)
                    else -> WindowsNearbyPairing.failureStatus(e)
                }
                val diagOrigin = lastOrigin ?: runCatching {
                    WindowsPairingProtocol.offer(text).getJSONArray("endpoints").optString(0).ifBlank { null }
                }.getOrNull()
                _failureHint.value = LanSyncDiagnostics.diagnose(e, diagOrigin).hint
            }
        }
    }
    fun confirmConnection(requestId: Long) = nearbyPairing.confirm(requestId)
    /** 扫码时的原因：二维码本身、设备名额和电脑返回的状态各有各的说法。 */
    private class PairProblem(val kind: SyncStatus.Kind, val arg: String? = null) : Exception()
    private fun commitPairing(peer: WindowsPeer) {
        // A new device is added beside the saved ones; re-pairing the same id refreshes it.
        val others = _saved.value.filterNot { it.id == peer.id }
        check(others.size < MAX_SAVED) { "too many saved devices" }
        persist(listOf(peer) + others)
        _saved.value = listOf(peer) + others
        _paired.value = peer
        activeFailures = 0
        _failureHint.value = null
        SettingsPreferences.setClipboardSyncPluginId(context, ID)
        SettingsPreferences.setClipboardSyncEnabled(context, true)
        _status.value = SyncStatus(SyncStatus.Kind.PAIRED_CHECKING, peer.name)
        reconnect.trySend(Unit)
    }
    private fun persist(list: List<WindowsPeer>) {
        if (persisted == list) return
        val array = JSONArray()
        list.forEach { peer ->
            array.put(JSONObject().put("id", peer.id).put("name", peer.name).put("origin", peer.origin)
                .put("fingerprint", peer.fingerprint).put("token", peer.token).put("client_id", peer.clientId))
        }
        check(prefs.edit().putString("peers", SecureValueCipher.encrypt(array.toString())).remove("peer").commit()) { "pairing save failed" }
        persisted = list
    }
    /** The last connected device moves to the front, so it is tried first next time. */
    private fun markConnected(peer: WindowsPeer) {
        val ordered = listOf(peer) + _saved.value.filterNot { it.id == peer.id }
        persist(ordered)
        _saved.value = ordered
    }
    /** Test the other saved devices once; the first that answers becomes the active one. */
    private suspend fun switchToReachable(failed: WindowsPeer): WindowsPeer? {
        for (other in _saved.value.filterNot { it.id == failed.id }) {
            val ok = runCatching {
                val (code, body) = withContext(Dispatchers.IO) { WindowsSecureTransport.request(other, "/api/status", null, true) }
                code == 200 && body?.optInt("v") == 2
            }.getOrDefault(false)
            _reachable.value = _reachable.value + (other.id to ok)
            if (ok && _paired.value == failed) {
                _paired.value = _saved.value.firstOrNull { it.id == other.id } ?: other
                return other
            }
        }
        return null
    }
    /** Use this saved device now (the user picked it in the list). */
    fun use(peer: WindowsPeer) {
        val chosen = _saved.value.firstOrNull { it.id == peer.id } ?: return
        _paired.value = chosen; activeFailures = 0
        _status.value = SyncStatus(SyncStatus.Kind.CONNECTING, chosen.name)
        connectNow()
    }
    /** Forget one saved device; with none left, sync is turned off as before. */
    fun forget(peer: WindowsPeer) {
        revokeGrants(peer)
        val remaining = _saved.value.filterNot { it.id == peer.id }
        if (remaining.isEmpty()) { forget(); return }
        persist(remaining)
        _saved.value = remaining
        _reachable.value = _reachable.value - peer.id
        pushReady.remove(peer.id); updatePolling()
        if (_paired.value?.id == peer.id) { _paired.value = remaining.first(); activeFailures = 0; reconnect.trySend(Unit) }
        _status.value = SyncStatus(SyncStatus.Kind.FORGOTTEN, peer.name)
    }
    /** It can no longer push here, and a device that registered here can no longer reach this one. */
    private fun revokeGrants(peer: WindowsPeer) {
        DeviceHost.revokeClient(peer.id)
        if (peer.clientId.isNotEmpty()) DeviceHost.revokeClient(peer.clientId)
    }
    fun forget() {
        _saved.value.forEach(::revokeGrants)
        SettingsPreferences.setClipboardSyncEnabled(context, false)
        stop(); _paired.value = null; _saved.value = emptyList(); _reachable.value = emptyMap(); persisted = null
        _failureHint.value = null
        pushReady.clear(); updatePolling()
        prefs.edit().remove("peer").remove("peers").apply()
        _status.value = SyncStatus(SyncStatus.Kind.DISCONNECTED)
        if (settingsUsers > 0) start()
    }
}
