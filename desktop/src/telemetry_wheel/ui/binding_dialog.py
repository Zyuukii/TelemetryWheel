"""Controller button binding preset & custom remapping dialog (DS4 / Xbox 360)."""

from __future__ import annotations

from PySide6.QtWidgets import (
    QComboBox,
    QDialog,
    QDialogButtonBox,
    QGridLayout,
    QHBoxLayout,
    QLabel,
    QVBoxLayout,
)

from telemetry_wheel.config import (
    DS4_TARGET_BUTTONS,
    WHEEL_BUTTON_NAMES,
    XBOX_TARGET_BUTTONS,
    AppConfig,
    BindingPresetName,
    get_preset_bindings,
)


class BindingDialog(QDialog):
    """Lets users pick Standard F1 25, Simplified, or per-button Custom controller mappings."""

    def __init__(self, config: AppConfig, parent=None) -> None:
        super().__init__(parent)
        self.setWindowTitle(f"Controller Bindings — {config.controller_mode.upper()}")
        self.setMinimumWidth(460)
        self._config = config
        self._mode = config.controller_mode
        self._targets = DS4_TARGET_BUTTONS if self._mode == "ds4" else XBOX_TARGET_BUTTONS
        self._combos: dict[str, QComboBox] = {}
        self._suppress_preset_switch = False

        layout = QVBoxLayout(self)
        layout.setSpacing(12)

        preset_row = QHBoxLayout()
        preset_row.addWidget(QLabel("Binding Preset:"))
        self._preset_combo = QComboBox()
        self._preset_combo.addItem("Standard F1 25 (Recommended)", "standard_f1")
        self._preset_combo.addItem("Simplified / Beginner", "simplified")
        self._preset_combo.addItem("Custom Mapping", "custom")
        idx = self._preset_combo.findData(config.active_preset)
        if idx >= 0:
            self._preset_combo.setCurrentIndex(idx)
        self._preset_combo.currentIndexChanged.connect(self._on_preset_changed)
        preset_row.addWidget(self._preset_combo, stretch=1)
        layout.addLayout(preset_row)

        grid = QGridLayout()
        grid.setSpacing(8)
        current = config.active_bindings(self._mode)
        for i, wheel_btn in enumerate(WHEEL_BUTTON_NAMES):
            row = i % 7
            col = (i // 7) * 2
            lbl = QLabel(wheel_btn.replace("_", " "))
            combo = QComboBox()
            for target in self._targets:
                combo.addItem(target, target)
            t_idx = combo.findData(current.get(wheel_btn, "NONE"))
            if t_idx >= 0:
                combo.setCurrentIndex(t_idx)
            combo.currentIndexChanged.connect(self._on_button_edited)
            grid.addWidget(lbl, row, col)
            grid.addWidget(combo, row, col + 1)
            self._combos[wheel_btn] = combo
        layout.addLayout(grid)

        buttons = QDialogButtonBox(
            QDialogButtonBox.StandardButton.Save | QDialogButtonBox.StandardButton.Cancel
        )
        buttons.accepted.connect(self._save_and_accept)
        buttons.rejected.connect(self.reject)
        layout.addWidget(buttons)

    def _on_preset_changed(self) -> None:
        preset: BindingPresetName = self._preset_combo.currentData()
        if preset == "custom":
            return
        mapping = get_preset_bindings(self._mode, preset)
        self._suppress_preset_switch = True
        try:
            for wheel_btn, combo in self._combos.items():
                idx = combo.findData(mapping.get(wheel_btn, "NONE"))
                if idx >= 0:
                    combo.setCurrentIndex(idx)
        finally:
            self._suppress_preset_switch = False

    def _on_button_edited(self) -> None:
        if self._suppress_preset_switch:
            return
        custom_idx = self._preset_combo.findData("custom")
        if custom_idx >= 0 and self._preset_combo.currentIndex() != custom_idx:
            self._preset_combo.setCurrentIndex(custom_idx)

    def _save_and_accept(self) -> None:
        preset: BindingPresetName = self._preset_combo.currentData()
        self._config.active_preset = preset
        if preset == "custom":
            for wheel_btn, combo in self._combos.items():
                self._config.set_custom_binding(wheel_btn, combo.currentData(), mode=self._mode)
        self._config.save()
        self.accept()
