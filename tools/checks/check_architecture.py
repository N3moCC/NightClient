#!/usr/bin/env python3
"""Architecture debt & anti-duplication ratchet report for NightClient."""

from __future__ import annotations

import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]

CEILINGS = {
    "default_nc_custom_modules": 10,
    "theme_mode_ternaries": 14,
    "skinview_action_branches": 22,
    "menu_controller_hud_if_branches": 0,
    "theme_mirror_files": 0,
}


def read_text(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def main() -> int:
    default_nc = read_text("themes/default/default.nc")
    custom_modules = re.findall(
        r'column\s*\([^)]*if\s*=\s*"module\.id=([a-zA-Z0-9_]+)"', default_nc
    )

    theme_ternaries = sum(
        len(re.findall(r"theme\.mode=='custom'", read_text(f"themes/default/{name}")))
        for name in ("default.nc", "controls.nc", "hud.nc")
    )

    skin_view = read_text("modules/ui/src/main/java/dev/nightclient/ui/skin/SkinView.java")
    action_branches = len(
        re.findall(
            r"(?:if|else\s+if)\s*\([^)]*(?:\.equals\(action\)|action\.startsWith\()",
            skin_view,
        )
    )

    menu_ctrl = read_text("modules/ui/src/main/java/dev/nightclient/ui/MenuController.java")
    panel_match = re.search(
        r"private\s+Settings\.Panel\s+panel\(String\s+id\)\s*\{(.*?)\n\s*\}",
        menu_ctrl,
        re.S,
    )
    hud_branches = (
        len(re.findall(r'\.equals\(id\)', panel_match.group(1))) if panel_match else 0
    )

    core_skins = ROOT / "modules/core/src/main/resources/assets/nightclient/skins"
    mirror_files = 0
    drift = []
    for name in ("default.nc", "controls.nc", "hud.nc", "theme-defaults.nc"):
        mirror = core_skins / name
        if mirror.exists():
            mirror_files += 1
            if mirror.read_bytes() != (ROOT / "themes/default" / name).read_bytes():
                drift.append(name)

    metrics = {
        "default_nc_custom_modules": len(custom_modules),
        "theme_mode_ternaries": theme_ternaries,
        "skinview_action_branches": action_branches,
        "menu_controller_hud_if_branches": hud_branches,
        "theme_mirror_files": mirror_files,
    }

    failed = False
    print("NightClient Architecture Ratchet Report")
    print("=" * 48)
    for key, value in metrics.items():
        ceiling = CEILINGS[key]
        status = "OK" if value <= ceiling else "BREACH"
        if value > ceiling:
            failed = True
        print(f"  {key:34s}: {value:4d} / {ceiling:4d}  [{status}]")
    if drift:
        failed = True
        print(f"  theme_mirror_drift                : {', '.join(drift)}  [BREACH]")
    else:
        print("  theme_mirror_drift                : none        [OK]")

    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
