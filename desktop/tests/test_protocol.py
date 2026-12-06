"""Unit tests & golden byte vectors for the shared binary UDP wire protocol."""

from __future__ import annotations

import math
import struct

import pytest

from telemetry_wheel.protocol import (
    CONTROL_PACKET_SIZE,
    CONTROL_STRUCT,
    PROTOCOL_MAGIC,
    TELEMETRY_PACKET_SIZE,
    ControlInput,
    DiscoveryBeacon,
    DrsState,
    HapticFlags,
    PacketType,
    ProtocolError,
    TelemetryFrame,
    WheelButton,
    clamp_axis,
    is_seq_newer,
)

# Shared golden byte vectors — mirrored verbatim in Android WireProtocolTest.kt
GOLDEN_CONTROL = ControlInput(
    seq=42,
    ts_ms=123456,
    steer=-0.5,
    throttle=0.75,
    brake=0.25,
    buttons=WheelButton.GEAR_UP | WheelButton.DRS | WheelButton.PAUSE,
    msg_type=PacketType.CONTROL_INPUT,
    flags=1,
)
GOLDEN_CONTROL_HEX = (
    "5754"  # magic 0x5457 LE
    "01"  # type CONTROL_INPUT
    "01"  # flags
    "2a000000"  # seq 42 LE
    "40e20100"  # ts_ms 123456 LE
    "000000bf"  # steer -0.5f LE
    "0000403f"  # throttle 0.75f LE
    "0000803e"  # brake 0.25f LE
    "0520"  # buttons: (1<<0)|(1<<2)|(1<<13) = 0x2005 LE
)

GOLDEN_TELEMETRY = TelemetryFrame(
    seq=99,
    echo_ts_ms=123456,
    speed_kph=238,
    gear=6,
    drs_state=DrsState.ACTIVE,
    rpm=11850,
    rev_pct=78,
    rev_bits=0x0FFF,
    lap=5,
    total_laps=20,
    pos=20,
    ers_pct=65,
    ers_mode=2,
    cur_lap_ms=58979,
    last_lap_ms=111570,
    fuel_kg=18.5,
    fuel_laps=12.25,
    haptic_flags=HapticFlags.REDLINE | HapticFlags.KERB,
    rumble_intensity=180,
    msg_type=PacketType.TELEMETRY,
    flags=0,
)
GOLDEN_TELEMETRY_HEX = (
    "5754"  # magic 0x5457 LE
    "10"  # type TELEMETRY
    "00"  # flags
    "63000000"  # seq 99 LE
    "40e20100"  # echo_ts_ms 123456 LE
    "ee00"  # speed_kph 238 LE
    "06"  # gear 6 (int8)
    "02"  # drs_state ACTIVE
    "4a2e"  # rpm 11850 LE
    "4e"  # rev_pct 78
    "ff0f"  # rev_bits 0x0FFF LE
    "05"  # lap 5
    "14"  # total_laps 20
    "14"  # pos 20
    "41"  # ers_pct 65
    "02"  # ers_mode 2
    "63e60000"  # cur_lap_ms 58979 LE
    "d2b30100"  # last_lap_ms 111570 LE
    "00009441"  # fuel_kg 18.5f LE
    "00004441"  # fuel_laps 12.25f LE
    "03"  # haptic_flags REDLINE|KERB = 0x03
    "b4"  # rumble_intensity 180
)


def test_packet_sizes() -> None:
    assert CONTROL_PACKET_SIZE == 26
    assert TELEMETRY_PACKET_SIZE == 44


def test_control_golden_vector() -> None:
    packed = GOLDEN_CONTROL.pack()
    assert len(packed) == 26
    assert packed.hex() == GOLDEN_CONTROL_HEX

    unpacked = ControlInput.unpack(bytes.fromhex(GOLDEN_CONTROL_HEX))
    assert unpacked == GOLDEN_CONTROL


def test_telemetry_golden_vector() -> None:
    packed = GOLDEN_TELEMETRY.pack()
    assert len(packed) == 44
    assert packed.hex() == GOLDEN_TELEMETRY_HEX

    unpacked = TelemetryFrame.unpack(bytes.fromhex(GOLDEN_TELEMETRY_HEX))
    assert unpacked == GOLDEN_TELEMETRY


def test_telemetry_reverse_gear() -> None:
    frame = TelemetryFrame(gear=-1, speed_kph=32)
    unpacked = TelemetryFrame.unpack(frame.pack())
    assert unpacked.gear == -1
    assert unpacked.speed_kph == 32


def test_control_clamps_out_of_range_and_non_finite() -> None:
    raw = CONTROL_STRUCT.pack(
        PROTOCOL_MAGIC,
        PacketType.CONTROL_INPUT,
        0,
        1,
        10,
        math.nan,
        1.75,
        -0.5,
        0xFFFF,
    )
    unpacked = ControlInput.unpack(raw)
    assert unpacked.steer == 0.0
    assert unpacked.throttle == 1.0
    assert unpacked.brake == 0.0
    assert unpacked.buttons == WheelButton(0x3FFF)

    assert clamp_axis(math.inf) == 0.0
    assert clamp_axis(-math.inf) == 0.0


def test_malformed_packets_raise_protocol_error() -> None:
    with pytest.raises(ProtocolError, match="short"):
        ControlInput.unpack(b"\x57\x54\x01")
    with pytest.raises(ProtocolError, match="magic"):
        ControlInput.unpack(b"\x00\x00" + b"\x00" * 24)
    with pytest.raises(ProtocolError, match="short"):
        TelemetryFrame.unpack(b"\x57\x54\x10")
    with pytest.raises(ProtocolError, match="magic"):
        TelemetryFrame.unpack(b"\x12\x34" + b"\x00" * 42)
    with pytest.raises(ProtocolError, match="type"):
        bad_type = struct.pack("<HBBIIfffH", PROTOCOL_MAGIC, 0x99, 0, 0, 0, 0.0, 0.0, 0.0, 0)
        ControlInput.unpack(bad_type)


def test_sequence_wrap_comparison() -> None:
    assert is_seq_newer(1, None)
    assert is_seq_newer(2, 1)
    assert not is_seq_newer(1, 2)
    assert not is_seq_newer(5, 5)
    assert is_seq_newer(0, 0xFFFFFFFF)
    assert not is_seq_newer(0xFFFFFFFF, 0)


def test_discovery_beacon_roundtrip() -> None:
    beacon = DiscoveryBeacon(host="SIM-RIG-PC", port=47801, mode="xbox360")
    encoded = beacon.encode()
    decoded = DiscoveryBeacon.decode(encoded)
    assert decoded == beacon

    with pytest.raises(ProtocolError):
        DiscoveryBeacon.decode(b"not-json")
    with pytest.raises(ProtocolError):
        DiscoveryBeacon.decode(b'{"magic":"NO"}')
