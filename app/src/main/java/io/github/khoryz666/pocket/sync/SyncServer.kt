package io.github.khoryz666.pocket.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import io.github.khoryz666.pocket.data.Library
import java.io.BufferedInputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SyncState(
    val paired: Boolean,
    /** When the last sync ended well, in milliseconds since 1970, or 0. */
    val lastSync: Long,
    val arriving: Arriving? = null,
    val error: String? = null,
)

data class Arriving(val number: Int, val of: Int, val name: String)

/** Lets the computer find this phone and send songs, while the app is open. */
class SyncServer(context: Context, private val library: Library, private val scope: CoroutineScope) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val saved = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val receiver = Receiver(library)
    private val oneAtATime = Mutex()

    private val _state = MutableStateFlow(SyncState(paired = code != null, lastSync = saved.getLong("last", 0)))
    val state: StateFlow<SyncState> = _state.asStateFlow()

    /** Set while the app is open. */
    private var listening: Job? = null
    private var socket: ServerSocket? = null
    private var announcement: NsdManager.RegistrationListener? = null

    private val code: String? get() = saved.getString("code", null)

    // The functions here are for the main thread. Only the waiting is done elsewhere.

    fun pair(code: String) {
        saved.edit().putString("code", code).remove("last").apply()
        _state.value = SyncState(paired = true, lastSync = 0)
        // The computer sees the phone come back, and tries again at once.
        socket?.let {
            unannounce()
            announce(it.localPort)
        }
    }

    fun start() {
        if (listening != null) return
        listening = scope.launch(Dispatchers.IO) {
            var server: ServerSocket? = null
            try {
                server = listen()
                // Not reached when the app was left while this waited for the port.
                withContext(Dispatchers.Main) {
                    socket = server
                    announce(server.localPort)
                }
                library.loaded.first { it }
                while (true) {
                    val peer = try { server.accept() } catch (_: IOException) { break }
                    peer.use { oneAtATime.withLock { serve(it) } }
                }
            } catch (e: IOException) {
                _state.update { it.copy(error = "Cannot listen for the computer: ${e.message}") }
            } finally {
                server?.close()
            }
        }
    }

    /** Stops listening. Songs that are arriving may finish. */
    fun stop() {
        unannounce()
        listening?.cancel()
        listening = null
        socket?.close() // Ends the wait for a connection, which cancelling does not.
        socket = null
    }

    private suspend fun listen(): ServerSocket {
        repeat(20) {
            // Taken for a moment when the app was left and opened again just now.
            try { return bind(PORT) } catch (_: IOException) { delay(100) }
        }
        // Another app has the port. The computer learns the new one from the announcement.
        return bind(0)
    }

    private fun bind(port: Int) = ServerSocket().apply {
        reuseAddress = true
        try { bind(InetSocketAddress(port)) } catch (e: IOException) { close(); throw e }
    }

    private fun unannounce() {
        announcement?.let { runCatching { nsd.unregisterService(it) } }
        announcement = null
    }

    private fun announce(port: Int) {
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) {}
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) {
                Log.w("Pocket", "announcing failed: $error")
            }
        }
        val info = NsdServiceInfo().apply {
            serviceName = "Pocket"
            serviceType = "_pocket._tcp"
            setPort(port)
        }
        // The computer can still be told the address when this fails.
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }.onSuccess { announcement = listener }
    }

    private fun serve(peer: Socket) {
        try {
            // The computer never pauses for long. A new connection waits for this one to be given up.
            peer.soTimeout = 15_000
            val done = receiver.receive(BufferedInputStream(peer.getInputStream()), peer.getOutputStream(), code) { i, n, name ->
                _state.update { it.copy(arriving = Arriving(i, n, name), error = null) }
            } ?: return
            Log.i("Pocket", "synced: $done")
            val now = System.currentTimeMillis()
            saved.edit().putLong("last", now).apply()
            _state.update { it.copy(lastSync = now, error = null) }
        } catch (e: SyncException) {
            _state.update { it.copy(error = e.message) }
        } catch (e: Exception) {
            Log.w("Pocket", "sync stopped", e)
            if (_state.value.arriving != null) _state.update { it.copy(error = "The connection was lost. It carries on by itself when the computer is back.") }
        } finally {
            _state.update { it.copy(arriving = null) }
        }
    }

    companion object {
        const val PORT = 45871

        /** This phone's addresses on local networks, for `pocket --phone`. */
        fun addresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp }.flatMap { it.inetAddresses.toList() }
                .filter { it is Inet4Address && it.isSiteLocalAddress }.mapNotNull { it.hostAddress }
        }.getOrDefault(emptyList())
    }
}
