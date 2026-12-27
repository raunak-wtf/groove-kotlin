package com.groove.music.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class Mode(val validated: Boolean, val manual: Boolean) {
    val offline get() = manual || !validated
}

// Serialized on Main. Duplicate capability callbacks must not restart the timer.
internal class ModePolicy(initial: Mode, private val scope: CoroutineScope, private val waitFor: suspend (Long) -> Unit = { delay(it) }) {
    private val state = MutableStateFlow(initial)
    val mode = state.asStateFlow()
    @Volatile private var candidate = initial.validated
    val switchingNetwork get() = !candidate && !state.value.offline
    private var pending: Job? = null

    fun network(valid: Boolean) {
        if (candidate == valid) return
        candidate = valid
        pending?.cancel()
        if (valid != state.value.validated) pending = scope.launch {
            // Short Wi-Fi handoffs should not clear a playing queue and its buffer.
            waitFor(when {
                valid -> 5000L
                PlaybackPriority.active -> 15_000L
                else -> 3000L
            })
            state.update { it.copy(validated = valid) }
        }
    }

    fun manual(value: Boolean) = state.update { it.copy(manual = value) }
}

internal class Connectivity(context: Context) {
    private val prefs = context.getSharedPreferences("connection", Context.MODE_PRIVATE)
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private fun valid(c: NetworkCapabilities?) =
        c?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    private var active = manager.activeNetwork
    private val policy = ModePolicy(Mode(valid(manager.getNetworkCapabilities(active)),
        prefs.getBoolean("manual", false)), scope)
    val mode = policy.mode
    val offline get() = mode.value.offline

    init {
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { active = network }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (active == network) policy.network(valid(caps))
            }
            override fun onLost(network: Network) {
                if (active == network) {
                    active = null
                    policy.network(false)
                }
            }
        }, android.os.Handler(android.os.Looper.getMainLooper()))
        active = manager.activeNetwork
        policy.network(valid(manager.getNetworkCapabilities(active)))
    }

    // Only called on Media3's blocking loader thread before a network open.
    // Keep reading an existing socket normally while Android revalidates Wi-Fi.
    internal fun awaitAudioNetwork() {
        val until = android.os.SystemClock.elapsedRealtime() + 15_000
        while (policy.switchingNetwork && android.os.SystemClock.elapsedRealtime() < until) {
            try {
                Thread.sleep(100)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                throw java.io.InterruptedIOException()
            }
        }
        if (offline || policy.switchingNetwork) throw java.io.IOException("Offline")
    }

    fun manual(value: Boolean) {
        prefs.edit().putBoolean("manual", value).apply()
        policy.manual(value)
    }
}
