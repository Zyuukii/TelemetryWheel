package com.telemetrywheel.app.net

/*
 * AI-developed real-time binary UDP client (TelemetryWheel).
 *
 * Streams 26-byte ControlInput datagrams at 100 Hz using a single pre-allocated
 * Little-Endian ByteBuffer (zero per-frame GC allocations) and decodes 44-byte
 * TelemetryFrame replies at 60 Hz with continuous echoed-timestamp RTT tracking.
 */

import android.os.SystemClock
import com.telemetrywheel.app.protocol.ControlInput
import com.telemetrywheel.app.protocol.TelemetryFrame
import com.telemetrywheel.app.protocol.WheelButton
import com.telemetrywheel.app.protocol.WireConstants
import com.telemetrywheel.app.state.DiagnosticsSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * High-frequency binary UDP client:
 * - TX: 100 Hz 26-byte ControlInput packets using a pre-allocated ByteBuffer
 * - RX: 60 Hz 44-byte TelemetryFrame replies with continuous RTT echo calculation
 */
class UdpWheelClient(
    private val onTelemetryFrame: (TelemetryFrame) -> Unit = {},
) {
    @Volatile var steer: Float = 0f
    @Volatile var throttle: Float = 0f
    @Volatile var brake: Float = 0f
    @Volatile var buttonsMask: Int = WheelButton.NONE
    @Volatile var rawAngleDeg: Float = 0f
    @Volatile var calibratedAngleDeg: Float = 0f

    private val _telemetry = MutableStateFlow(TelemetryFrame())
    val telemetry: StateFlow<TelemetryFrame> = _telemetry.asStateFlow()

    private val _diagnostics = MutableStateFlow(DiagnosticsSnapshot())
    val diagnostics: StateFlow<DiagnosticsSnapshot> = _diagnostics.asStateFlow()

    private var txJob: Job? = null
    private var rxJob: Job? = null
    private var socket: DatagramSocket? = null

    fun connect(scope: CoroutineScope, hostIp: String, port: Int) {
        disconnect()
        val trimmed = hostIp.trim()
        if (trimmed.isEmpty()) return

        val endpointLabel = "$trimmed:$port"
        val sock = DatagramSocket().apply { soTimeout = 250 }
        socket = sock

        var txSeq = 0L
        var txCount = 0
        var rxCount = 0
        var txHz = 0
        var rxHz = 0
        var lastStatsMs = SystemClock.elapsedRealtime()
        var lastRxMs = 0L
        var smoothedRtt = 0f
        val rttHistory = ArrayDeque<Int>(40)

        txJob = scope.launch(Dispatchers.IO) {
            val address = try {
                InetAddress.getByName(trimmed)
            } catch (_: Exception) {
                _diagnostics.value = DiagnosticsSnapshot(connected = false, endpoint = "DNS error")
                return@launch
            }
            val txBytes = ByteArray(WireConstants.CONTROL_PACKET_SIZE)
            val txBuf = ByteBuffer.wrap(txBytes).order(ByteOrder.LITTLE_ENDIAN)
            val txPkt = DatagramPacket(txBytes, txBytes.size, address, port)

            while (isActive) {
                val nowMs = SystemClock.elapsedRealtime()
                txSeq = (txSeq + 1L) and 0xFFFFFFFFL
                ControlInput(
                    seq = txSeq,
                    tsMs = nowMs and 0xFFFFFFFFL,
                    steer = steer,
                    throttle = throttle,
                    brake = brake,
                    buttons = buttonsMask,
                ).packInto(txBuf)

                try {
                    sock.send(txPkt)
                    txCount++
                } catch (_: Exception) {
                    if (!isActive) break
                }

                if (nowMs - lastStatsMs >= 250L) {
                    val elapsedSec = (nowMs - lastStatsMs) / 1000f
                    txHz = (txCount / elapsedSec).toInt()
                    rxHz = (rxCount / elapsedSec).toInt()
                    txCount = 0
                    rxCount = 0
                    lastStatsMs = nowMs

                    val telAge = if (lastRxMs > 0L) nowMs - lastRxMs else -1L
                    val isConn = lastRxMs > 0L && telAge < 1_500L
                    val latestTel = _telemetry.value
                    _diagnostics.value = DiagnosticsSnapshot(
                        connected = isConn,
                        endpoint = endpointLabel,
                        rttMs = if (isConn) smoothedRtt.toInt().coerceIn(0, 999) else 0,
                        rttHistory = rttHistory.toList(),
                        txHz = txHz,
                        rxHz = rxHz,
                        rawAngleDeg = rawAngleDeg,
                        calibratedAngleDeg = calibratedAngleDeg,
                        steerOut = steer,
                        throttleOut = throttle,
                        brakeOut = brake,
                        buttonsMask = buttonsMask,
                        hapticFlags = latestTel.hapticFlags,
                        rumbleIntensity = latestTel.rumbleIntensity,
                        telemetryAgeMs = telAge,
                    )
                }
                delay(10L) // ~100 Hz control loop
            }
        }

        rxJob = scope.launch(Dispatchers.IO) {
            val rxBytes = ByteArray(128)
            val rxPkt = DatagramPacket(rxBytes, rxBytes.size)
            while (isActive) {
                try {
                    sock.receive(rxPkt)
                    val frame = TelemetryFrame.unpack(rxPkt.data, rxPkt.length)
                    val nowMs = SystemClock.elapsedRealtime()
                    lastRxMs = nowMs
                    rxCount++

                    if (frame.echoTsMs > 0L) {
                        val rawRtt = ((nowMs and 0xFFFFFFFFL) - frame.echoTsMs) and 0xFFFFFFFFL
                        if (rawRtt in 0L..999L) {
                            smoothedRtt = if (smoothedRtt <= 0.1f) {
                                rawRtt.toFloat()
                            } else {
                                smoothedRtt * 0.75f + rawRtt.toFloat() * 0.25f
                            }
                            if (rttHistory.size >= 40) rttHistory.removeFirst()
                            rttHistory.addLast(rawRtt.toInt())
                        }
                    }

                    if (frame.msgType == WireConstants.TYPE_TELEMETRY) {
                        _telemetry.value = frame
                        onTelemetryFrame(frame)
                    }
                } catch (_: SocketTimeoutException) {
                    // Normal polling timeout
                } catch (_: Exception) {
                    if (!isActive) break
                }
            }
        }
    }

    fun disconnect() {
        txJob?.cancel()
        rxJob?.cancel()
        txJob = null
        rxJob = null
        runCatching { socket?.close() }
        socket = null
        _diagnostics.value = DiagnosticsSnapshot(connected = false)
    }
}
