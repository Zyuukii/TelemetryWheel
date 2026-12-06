"""Unit tests for Desktop configuration, presets, and JSON persistence."""

from __future__ import annotations

from pathlib import Path

import pytest

from telemetry_wheel.config import (
    SIMPLIFIED_DS4,
    STANDARD_F1_DS4,
    STANDARD_F1_XBOX,
    AppConfig,
)


def test_default_config_and_presets() -> None:
    cfg = AppConfig()
    assert cfg.controller_mode == "ds4"
    assert cfg.active_bindings() == STANDARD_F1_DS4
    assert cfg.active_bindings("xbox360") == STANDARD_F1_XBOX

    cfg.active_preset = "simplified"
    assert cfg.active_bindings("ds4") == SIMPLIFIED_DS4
    assert cfg.active_bindings("xbox360")["GEAR_UP"] == "A"


def test_custom_binding_override_and_validation() -> None:
    cfg = AppConfig()
    cfg.set_custom_binding("DRS", "CROSS", mode="ds4")
    assert cfg.active_preset == "custom"
    assert cfg.active_bindings("ds4")["DRS"] == "CROSS"

    with pytest.raises(ValueError, match="Unknown wheel button"):
        cfg.set_custom_binding("INVALID", "CROSS")
    with pytest.raises(ValueError, match="Invalid ds4 target"):
        cfg.set_custom_binding("DRS", "RB", mode="ds4")


def test_config_save_and_load_roundtrip(tmp_path: Path) -> None:
    path = tmp_path / "subdir" / "config.json"
    cfg = AppConfig(controller_mode="xbox360", f1_udp_port=20888, minimize_to_tray=True)
    cfg.set_custom_binding("PIT", "Y", mode="xbox360")
    cfg.save(path)

    loaded = AppConfig.load(path)
    assert loaded.controller_mode == "xbox360"
    assert loaded.f1_udp_port == 20888
    assert loaded.minimize_to_tray is True
    assert loaded.active_bindings("xbox360")["PIT"] == "Y"


def test_config_load_corrupt_falls_back_to_defaults(tmp_path: Path) -> None:
    bad = tmp_path / "broken.json"
    bad.write_text("{not valid json", encoding="utf-8")
    loaded = AppConfig.load(bad)
    assert loaded.controller_mode == "ds4"
    assert loaded.f1_udp_port == 20777
