package com.telemetrywheel.app.net

import android.os.SystemClock
import com.telemetrywheel.app.protocol.WireConstants
import com.telemetrywheel.app.state.DiscoveredPc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

/**
 * Listens on UDP :47800 for Desktop Companion LAN discovery beacons.
 */
class PcDiscovery(private val port: Int = WireConstants.DEFAULT_DISCOVERY_PORT) {

    private val _discovered = MutableStateFlow<List<DiscoveredPc>>(emptyList())
    val discovered: StateFlow<List<DiscoveredPc>> = _discovered.asStateFlow()

    private var job: Job? = null
    private var socket: DatagramSocket? = null

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            val map = LinkedHashMap<String, DiscoveredPc>()
            val sock = try {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 500
                    bind(InetSocketAddress(port))
                }
            } catch (_: Exception) {
                return@launch
            }
            socket = sock
            val buf = ByteArray(512)
            val pkt = DatagramPacket(buf, buf.size)
            try {
                while (isActive) {
                    try {
                        sock.receive(pkt)
                        val jsonStr = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                        val obj = JSONObject(jsonStr)
                        if (obj.optString("magic") == "TW") {
                            val ip = pkt.address.hostAddress ?: continue
                            val host = obj.optString("host", ip)
                            val ctrlPort = obj.optInt("port", WireConstants.DEFAULT_CONTROL_PORT)
                            val mode = obj.optString("mode", "ds4")
                            map[ip] = DiscoveredPc(
                                host = host,
                                ip = ip,
                                port = ctrlPort,
                                mode = mode,
                                lastSeenMs = SystemClock.elapsedRealtime(),
                            )
                        }
                    } catch (_: SocketTimeoutException) {
                        // Prune stale hosts on timeout tick
                    } catch (_: Exception) {
                        delay(150)
                    }
                    val now = SystemClock.elapsedRealtime()
                    map.entries.removeIf { now - it.value.lastSeenMs > 5_000L }
                    _discovered.value = map.values.toList()
                }
            } finally {
                runCatching { sock.close() }
                socket = null
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        runCatching { socket?.close() }
        socket = null
    }
}
