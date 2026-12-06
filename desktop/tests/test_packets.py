"""Unit tests for the EA Sports F1 25 binary UDP telemetry packet parser."""

from __future__ import annotations

import struct

from telemetry_wheel.telemetry.packets import (
    CAR_STATUS_STRIDE,
    CAR_TELEMETRY_STRIDE,
    F1_HEADER_SIZE,
    LAP_DATA_STRIDE,
    PACKET_ID_CAR_STATUS,
    PACKET_ID_CAR_TELEMETRY,
    PACKET_ID_LAP_DATA,
    PACKET_ID_MOTION_EX,
    PACKET_ID_SESSION,
    ParsedCarStatus,
    ParsedCarTelemetry,
    ParsedLapData,
    ParsedMotionEx,
    ParsedSession,
    build_f1_header,
    parse_f1_packet,
)


def test_parse_session_packet() -> None:
    hdr = build_f1_header(PACKET_ID_SESSION)
    body = struct.pack("<BbbBHB", 0, 34, 26, 20, 5412, 10)
    parsed = parse_f1_packet(hdr + body)
    assert isinstance(parsed, ParsedSession)
    assert parsed.header.packet_format == 2025
    assert parsed.total_laps == 20
    assert parsed.session_type == 10


def test_parse_lap_data_packet_for_player_index() -> None:
    car_idx = 3
    hdr = build_f1_header(PACKET_ID_LAP_DATA, player_car_index=car_idx)
    buf = bytearray(F1_HEADER_SIZE + 22 * LAP_DATA_STRIDE + 2)
    buf[:F1_HEADER_SIZE] = hdr
    offset = F1_HEADER_SIZE + car_idx * LAP_DATA_STRIDE
    struct.pack_into(
        "<IIHBHBHBHBfffBB",
        buf,
        offset,
        111570,  # lastLapMs
        58979,  # curLapMs
        28000,
        0,
        30000,
        0,
        450,
        0,
        12000,
        0,
        3200.0,
        15000.0,
        0.0,
        20,  # carPosition
        5,  # currentLapNum
    )
    parsed = parse_f1_packet(bytes(buf))
    assert isinstance(parsed, ParsedLapData)
    assert parsed.last_lap_ms == 111570
    assert parsed.current_lap_ms == 58979
    assert parsed.car_position == 20
    assert parsed.current_lap_num == 5


def test_parse_car_telemetry_packet_22_and_24_cars() -> None:
    for car_count in (22, 24):
        car_idx = 2
        hdr = build_f1_header(PACKET_ID_CAR_TELEMETRY, player_car_index=car_idx)
        buf = bytearray(F1_HEADER_SIZE + car_count * CAR_TELEMETRY_STRIDE + 3)
        buf[:F1_HEADER_SIZE] = hdr
        offset = F1_HEADER_SIZE + car_idx * CAR_TELEMETRY_STRIDE
        struct.pack_into(
            "<HfffBbHBBH",
            buf,
            offset,
            238,  # speed
            0.92,  # throttle
            -0.15,  # steer
            0.0,  # brake
            0,  # clutch
            6,  # gear
            11450,  # rpm
            1,  # drs
            72,  # revLightsPct
            0x03FF,  # revLightsBitValue
        )
        struct.pack_into("<4B", buf, offset + CAR_TELEMETRY_STRIDE - 4, 0, 1, 0, 1)

        parsed = parse_f1_packet(bytes(buf))
        assert isinstance(parsed, ParsedCarTelemetry)
        assert parsed.speed_kph == 238
        assert parsed.gear == 6
        assert parsed.engine_rpm == 11450
        assert parsed.drs_active is True
        assert parsed.rev_lights_pct == 72
        assert parsed.rev_lights_bits == 0x03FF
        assert parsed.surface_types == (0, 1, 0, 1)


def test_parse_car_status_packet() -> None:
    car_idx = 1
    hdr = build_f1_header(PACKET_ID_CAR_STATUS, player_car_index=car_idx)
    buf = bytearray(F1_HEADER_SIZE + 22 * CAR_STATUS_STRIDE)
    buf[:F1_HEADER_SIZE] = hdr
    offset = F1_HEADER_SIZE + car_idx * CAR_STATUS_STRIDE
    struct.pack_into(
        "<BBBBBfffHHBBHBBBbfffB",
        buf,
        offset,
        0,
        0,
        1,
        56,
        0,
        24.5,  # fuelInTank
        110.0,  # fuelCapacity
        14.2,  # fuelRemainingLaps
        13000,  # maxRPM
        3500,  # idleRPM
        8,  # maxGears
        1,  # drsAllowed
        120,  # drsActDist
        16,
        16,
        4,
        0,
        500000.0,
        120000.0,
        2_600_000.0,  # ersStoreEnergy = 65%
        2,  # ersDeployMode = hotlap
    )
    parsed = parse_f1_packet(bytes(buf))
    assert isinstance(parsed, ParsedCarStatus)
    assert abs(parsed.fuel_in_tank - 24.5) < 1e-4
    assert abs(parsed.fuel_remaining_laps - 14.2) < 1e-4
    assert parsed.drs_allowed is True
    assert parsed.ers_pct == 65
    assert parsed.ers_deploy_mode == 2


def test_parse_motion_ex_packet() -> None:
    hdr = build_f1_header(PACKET_ID_MOTION_EX)
    body = struct.pack(
        "<4f4f4f4f4f",
        0.0,
        0.0,
        0.0,
        0.0,  # suspPos
        0.1,
        -0.45,
        0.2,
        0.15,  # suspVel
        0.0,
        0.0,
        0.0,
        0.0,  # suspAcc
        60.0,
        60.0,
        60.0,
        60.0,  # wheelSpeed
        0.05,
        0.38,
        0.02,
        0.04,  # wheelSlipRatio
    )
    parsed = parse_f1_packet(hdr + body)
    assert isinstance(parsed, ParsedMotionEx)
    assert abs(parsed.max_suspension_velocity - 0.45) < 1e-5
    assert abs(parsed.max_wheel_slip_ratio - 0.38) < 1e-5


def test_malformed_and_ignored_packets_return_none() -> None:
    assert parse_f1_packet(b"short") is None
    # Unknown/ignored packet id 9 (lobby)
    assert parse_f1_packet(build_f1_header(9) + b"\x00" * 50) is None
    # Truncated telemetry packet
    assert parse_f1_packet(build_f1_header(PACKET_ID_CAR_TELEMETRY) + b"\x00" * 10) is None
