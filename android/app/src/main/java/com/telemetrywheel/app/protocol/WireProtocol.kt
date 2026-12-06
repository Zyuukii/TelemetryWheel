package com.telemetrywheel.app.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

object WireConstants {
    const val PROTOCOL_MAGIC: Int = 0x5457 // 'TW'
    const val PROTOCOL_VERSION: Int = 1

    const val DEFAULT_DISCOVERY_PORT: Int = 47800
    const val DEFAULT_CONTROL_PORT: Int = 47801

    const val TYPE_CONTROL_INPUT: Int = 0x01
    const val TYPE_PING: Int = 0x02
    const val TYPE_PONG: Int = 0x03
    const val TYPE_TELEMETRY: Int = 0x10

    const val CONTROL_PACKET_SIZE: Int = 26
    const val TELEMETRY_PACKET_SIZE: Int = 44
}

object WheelButton {
    const val NONE: Int = 0
    const val GEAR_UP: Int = 1 shl 0
    const val GEAR_DOWN: Int = 1 shl 1
    const val DRS: Int = 1 shl 2
    const val ERS: Int = 1 shl 3
    const val MFD: Int = 1 shl 4
    const val PIT: Int = 1 shl 5
    const val RADIO: Int = 1 shl 6
    const val LOOK: Int = 1 shl 7
    const val CLUTCH_RELEASE: Int = 1 shl 8
    const val DPAD_UP: Int = 1 shl 9
    const val DPAD_DOWN: Int = 1 shl 10
    const val DPAD_LEFT: Int = 1 shl 11
    const val DPAD_RIGHT: Int = 1 shl 12
    const val PAUSE: Int = 1 shl 13
    const val VALID_MASK: Int = 0x3FFF
}

object HapticFlags {
    const val NONE: Int = 0
    const val REDLINE: Int = 1 shl 0
    const val KERB: Int = 1 shl 1
    const val WHEELSPIN: Int = 1 shl 2
    const val DRS_ACTIVE: Int = 1 shl 3
    const val VALID_MASK: Int = 0x0F
}

enum class DrsState(val code: Int) {
    OFF(0),
    AVAILABLE(1),
    ACTIVE(2);

    companion object {
        fun fromCode(code: Int): DrsState = entries.firstOrNull { it.code == code } ?: OFF
    }
}

class ProtocolException(message: String) : IllegalArgumentException(message)

data class ControlInput(
    val seq: Long = 0L,
    val tsMs: Long = 0L,
    val steer: Float = 0f,
    val throttle: Float = 0f,
    val brake: Float = 0f,
    val buttons: Int = WheelButton.NONE,
    val msgType: Int = WireConstants.TYPE_CONTROL_INPUT,
    val flags: Int = 0,
) {
    fun packInto(buffer: ByteBuffer): ByteBuffer {
        buffer.clear()
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        buffer.putShort(WireConstants.PROTOCOL_MAGIC.toShort())
        buffer.put((msgType and 0xFF).toByte())
        buffer.put((flags and 0xFF).toByte())
        buffer.putInt((seq and 0xFFFFFFFFL).toInt())
        buffer.putInt((tsMs and 0xFFFFFFFFL).toInt())
        buffer.putFloat(clampAxis(steer, -1f, 1f))
        buffer.putFloat(clampAxis(throttle, 0f, 1f))
        buffer.putFloat(clampAxis(brake, 0f, 1f))
        buffer.putShort((buttons and 0xFFFF).toShort())
        buffer.flip()
        return buffer
    }

    fun pack(): ByteArray {
        val out = ByteArray(WireConstants.CONTROL_PACKET_SIZE)
        packInto(ByteBuffer.wrap(out))
        return out
    }

    companion object {
        fun unpack(bytes: ByteArray, length: Int = bytes.size): ControlInput {
            if (length < WireConstants.CONTROL_PACKET_SIZE) {
                throw ProtocolException(
                    "Control packet too short: got $length bytes, need ${WireConstants.CONTROL_PACKET_SIZE}"
                )
            }
            val buf = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN)
            val magic = buf.short.toInt() and 0xFFFF
            if (magic != WireConstants.PROTOCOL_MAGIC) {
                throw ProtocolException("Invalid magic: 0x${magic.toString(16)}")
            }
            val msgType = buf.get().toInt() and 0xFF
            if (msgType != WireConstants.TYPE_CONTROL_INPUT && msgType != WireConstants.TYPE_PING) {
                throw ProtocolException("Unexpected control packet type: 0x${msgType.toString(16)}")
            }
            val flags = buf.get().toInt() and 0xFF
            val seq = buf.int.toLong() and 0xFFFFFFFFL
            val tsMs = buf.int.toLong() and 0xFFFFFFFFL
            val steer = clampAxis(buf.float, -1f, 1f)
            val throttle = clampAxis(buf.float, 0f, 1f)
            val brake = clampAxis(buf.float, 0f, 1f)
            val buttons = (buf.short.toInt() and 0xFFFF) and WheelButton.VALID_MASK
            return ControlInput(
                seq = seq,
                tsMs = tsMs,
                steer = steer,
                throttle = throttle,
                brake = brake,
                buttons = buttons,
                msgType = msgType,
                flags = flags,
            )
        }
    }
}

data class TelemetryFrame(
    val seq: Long = 0L,
    val echoTsMs: Long = 0L,
    val speedKph: Int = 0,
    val gear: Int = 0,
    val drsState: DrsState = DrsState.OFF,
    val rpm: Int = 0,
    val revPct: Int = 0,
    val revBits: Int = 0,
    val lap: Int = 0,
    val totalLaps: Int = 0,
    val pos: Int = 0,
    val ersPct: Int = 0,
    val ersMode: Int = 0,
    val curLapMs: Long = 0L,
    val lastLapMs: Long = 0L,
    val fuelKg: Float = 0f,
    val fuelLaps: Float = 0f,
    val hapticFlags: Int = HapticFlags.NONE,
    val rumbleIntensity: Int = 0,
    val msgType: Int = WireConstants.TYPE_TELEMETRY,
    val flags: Int = 0,
) {
    fun packInto(buffer: ByteBuffer): ByteBuffer {
        buffer.clear()
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        buffer.putShort(WireConstants.PROTOCOL_MAGIC.toShort())
        buffer.put((msgType and 0xFF).toByte())
        buffer.put((flags and 0xFF).toByte())
        buffer.putInt((seq and 0xFFFFFFFFL).toInt())
        buffer.putInt((echoTsMs and 0xFFFFFFFFL).toInt())
        buffer.putShort((speedKph.coerceIn(0, 65535)).toShort())
        buffer.put((gear.coerceIn(-128, 127)).toByte())
        buffer.put((drsState.code and 0xFF).toByte())
        buffer.putShort((rpm.coerceIn(0, 65535)).toShort())
        buffer.put((revPct.coerceIn(0, 100)).toByte())
        buffer.putShort((revBits and 0xFFFF).toShort())
        buffer.put((lap.coerceIn(0, 255)).toByte())
        buffer.put((totalLaps.coerceIn(0, 255)).toByte())
        buffer.put((pos.coerceIn(0, 255)).toByte())
        buffer.put((ersPct.coerceIn(0, 100)).toByte())
        buffer.put((ersMode.coerceIn(0, 255)).toByte())
        buffer.putInt((curLapMs and 0xFFFFFFFFL).toInt())
        buffer.putInt((lastLapMs and 0xFFFFFFFFL).toInt())
        buffer.putFloat(if (fuelKg.isFinite()) fuelKg else 0f)
        buffer.putFloat(if (fuelLaps.isFinite()) fuelLaps else 0f)
        buffer.put((hapticFlags and 0xFF).toByte())
        buffer.put((rumbleIntensity.coerceIn(0, 255)).toByte())
        buffer.flip()
        return buffer
    }

    fun pack(): ByteArray {
        val out = ByteArray(WireConstants.TELEMETRY_PACKET_SIZE)
        packInto(ByteBuffer.wrap(out))
        return out
    }

    companion object {
        fun unpack(bytes: ByteArray, length: Int = bytes.size): TelemetryFrame {
            if (length < WireConstants.TELEMETRY_PACKET_SIZE) {
                throw ProtocolException(
                    "Telemetry packet too short: got $length bytes, need ${WireConstants.TELEMETRY_PACKET_SIZE}"
                )
            }
            val buf = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN)
            val magic = buf.short.toInt() and 0xFFFF
            if (magic != WireConstants.PROTOCOL_MAGIC) {
                throw ProtocolException("Invalid magic: 0x${magic.toString(16)}")
            }
            val msgType = buf.get().toInt() and 0xFF
            if (msgType != WireConstants.TYPE_TELEMETRY && msgType != WireConstants.TYPE_PONG) {
                throw ProtocolException("Unexpected telemetry packet type: 0x${msgType.toString(16)}")
            }
            val flags = buf.get().toInt() and 0xFF
            val seq = buf.int.toLong() and 0xFFFFFFFFL
            val echoTsMs = buf.int.toLong() and 0xFFFFFFFFL
            val speedKph = buf.short.toInt() and 0xFFFF
            val gear = buf.get().toInt() // signed int8
            val drsState = DrsState.fromCode(buf.get().toInt() and 0xFF)
            val rpm = buf.short.toInt() and 0xFFFF
            val revPct = (buf.get().toInt() and 0xFF).coerceAtMost(100)
            val revBits = buf.short.toInt() and 0xFFFF
            val lap = buf.get().toInt() and 0xFF
            val totalLaps = buf.get().toInt() and 0xFF
            val pos = buf.get().toInt() and 0xFF
            val ersPct = (buf.get().toInt() and 0xFF).coerceAtMost(100)
            val ersMode = buf.get().toInt() and 0xFF
            val curLapMs = buf.int.toLong() and 0xFFFFFFFFL
            val lastLapMs = buf.int.toLong() and 0xFFFFFFFFL
            val fuelKgRaw = buf.float
            val fuelLapsRaw = buf.float
            val hapticFlags = (buf.get().toInt() and 0xFF) and HapticFlags.VALID_MASK
            val rumbleIntensity = buf.get().toInt() and 0xFF

            return TelemetryFrame(
                seq = seq,
                echoTsMs = echoTsMs,
                speedKph = speedKph,
                gear = gear,
                drsState = drsState,
                rpm = rpm,
                revPct = revPct,
                revBits = revBits,
                lap = lap,
                totalLaps = totalLaps,
                pos = pos,
                ersPct = ersPct,
                ersMode = ersMode,
                curLapMs = curLapMs,
                lastLapMs = lastLapMs,
                fuelKg = if (fuelKgRaw.isFinite()) fuelKgRaw else 0f,
                fuelLaps = if (fuelLapsRaw.isFinite()) fuelLapsRaw else 0f,
                hapticFlags = hapticFlags,
                rumbleIntensity = rumbleIntensity,
                msgType = msgType,
                flags = flags,
            )
        }
    }
}

fun clampAxis(value: Float, low: Float = -1f, high: Float = 1f): Float {
    if (!value.isFinite()) return 0f
    return value.coerceIn(low, high)
}

fun formatLapTime(ms: Long): String {
    if (ms <= 0L) return "0:00.000"
    val minutes = ms / 60_000L
    val seconds = (ms % 60_000L) / 1_000L
    val millis = ms % 1_000L
    return "%d:%02d.%03d".format(minutes, seconds, millis)
}
