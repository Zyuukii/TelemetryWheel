package com.telemetrywheel.app

import com.telemetrywheel.app.protocol.ControlInput
import com.telemetrywheel.app.protocol.DrsState
import com.telemetrywheel.app.protocol.HapticFlags
import com.telemetrywheel.app.protocol.ProtocolException
import com.telemetrywheel.app.protocol.TelemetryFrame
import com.telemetrywheel.app.protocol.WheelButton
import com.telemetrywheel.app.protocol.WireConstants
import com.telemetrywheel.app.protocol.formatLapTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WireProtocolTest {

    // Must remain byte-for-byte identical to desktop/tests/test_protocol.py
    private val goldenControl = ControlInput(
        seq = 42L,
        tsMs = 123456L,
        steer = -0.5f,
        throttle = 0.75f,
        brake = 0.25f,
        buttons = WheelButton.GEAR_UP or WheelButton.DRS or WheelButton.PAUSE,
        msgType = WireConstants.TYPE_CONTROL_INPUT,
        flags = 1,
    )

    private val goldenControlHex =
        "5754" +
            "01" +
            "01" +
            "2a000000" +
            "40e20100" +
            "000000bf" +
            "0000403f" +
            "0000803e" +
            "0520"

    private val goldenTelemetry = TelemetryFrame(
        seq = 99L,
        echoTsMs = 123456L,
        speedKph = 238,
        gear = 6,
        drsState = DrsState.ACTIVE,
        rpm = 11850,
        revPct = 78,
        revBits = 0x0FFF,
        lap = 5,
        totalLaps = 20,
        pos = 20,
        ersPct = 65,
        ersMode = 2,
        curLapMs = 58979L,
        lastLapMs = 111570L,
        fuelKg = 18.5f,
        fuelLaps = 12.25f,
        hapticFlags = HapticFlags.REDLINE or HapticFlags.KERB,
        rumbleIntensity = 180,
        msgType = WireConstants.TYPE_TELEMETRY,
        flags = 0,
    )

    private val goldenTelemetryHex =
        "5754" +
            "10" +
            "00" +
            "63000000" +
            "40e20100" +
            "ee00" +
            "06" +
            "02" +
            "4a2e" +
            "4e" +
            "ff0f" +
            "05" +
            "14" +
            "14" +
            "41" +
            "02" +
            "63e60000" +
            "d2b30100" +
            "00009441" +
            "00004441" +
            "03" +
            "b4"

    @Test
    fun controlInputMatchesPythonGoldenHex() {
        val packed = goldenControl.pack()
        assertEquals(WireConstants.CONTROL_PACKET_SIZE, packed.size)
        assertEquals(goldenControlHex, packed.toHexString())

        val unpacked = ControlInput.unpack(goldenControlHex.hexToBytes())
        assertEquals(goldenControl, unpacked)
    }

    @Test
    fun telemetryFrameMatchesPythonGoldenHex() {
        val packed = goldenTelemetry.pack()
        assertEquals(WireConstants.TELEMETRY_PACKET_SIZE, packed.size)
        assertEquals(goldenTelemetryHex, packed.toHexString())

        val unpacked = TelemetryFrame.unpack(goldenTelemetryHex.hexToBytes())
        assertEquals(goldenTelemetry, unpacked)
    }

    @Test
    fun reverseGearSurvivesRoundTrip() {
        val frame = TelemetryFrame(gear = -1, speedKph = 32)
        val unpacked = TelemetryFrame.unpack(frame.pack())
        assertEquals(-1, unpacked.gear)
        assertEquals(32, unpacked.speedKph)
    }

    @Test
    fun invalidPacketsThrowProtocolException() {
        assertThrows(ProtocolException::class.java) {
            ControlInput.unpack(byteArrayOf(0x57, 0x54))
        }
        assertThrows(ProtocolException::class.java) {
            TelemetryFrame.unpack(ByteArray(44))
        }
    }

    @Test
    fun formatLapTimeFormatsProperly() {
        assertEquals("0:58.979", formatLapTime(58979L))
        assertEquals("1:51.570", formatLapTime(111570L))
        assertEquals("0:00.000", formatLapTime(0L))
    }

    private fun ByteArray.toHexString(): String =
        joinToString(separator = "") { b -> "%02x".format(b.toInt() and 0xFF) }

    private fun String.hexToBytes(): ByteArray =
        ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}
