#!/usr/bin/env python3
"""Static dark palette contrast check; not a device screenshot or accessibility audit."""
import re
import xml.etree.ElementTree as ET
from pathlib import Path

root = Path(__file__).resolve().parent.parent
colors = {node.attrib["name"]: node.text.strip()
          for node in ET.parse(root / "app/src/main/res/values/colors.xml").getroot()}
pairs = [
    ("euy_text", "euy_bg"),
    ("euy_text", "euy_surface"),
    ("euy_text", "euy_surface_high"),
    ("euy_muted", "euy_bg"),
    ("euy_muted", "euy_surface"),
    ("euy_accent", "euy_surface"),
    ("euy_action_text", "euy_action"),
    ("euy_danger_text", "euy_danger"),
    ("euy_disabled_text", "euy_disabled"),
]

def luminance(value):
    if not re.fullmatch(r"#[0-9A-Fa-f]{6}", value):
        raise ValueError("expected an opaque RGB color")
    srgb = [int(value[i:i+2], 16) / 255 for i in (1, 3, 5)]
    linear = [v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in srgb]
    return sum(v * weight for v, weight in zip(linear, (0.2126, 0.7152, 0.0722)))

for foreground, background in pairs:
    a, b = sorted((luminance(colors[foreground]), luminance(colors[background])))
    ratio = (b + 0.05) / (a + 0.05)
    if ratio < 4.5:
        raise SystemExit(f"Contrast FAIL: {foreground} / {background}: {ratio:.2f}")
    print(f"Contrast PASS: {foreground} / {background}: {ratio:.2f}:1")

style = ET.parse(root / "app/src/main/res/values/styles.xml").getroot().find("style[@name='AppTheme']")
if style is None or style.attrib.get("parent") != "android:style/Theme.Material.NoActionBar":
    raise SystemExit("Expected dark Material parent")
print("Dark palette static checks PASS")
