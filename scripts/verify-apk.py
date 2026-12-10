#!/usr/bin/env python3
"""Check APK packaging, not hardware, signing trust or license compliance."""
import argparse
import hashlib
from pathlib import Path
import zipfile

def inspect(path, mode):
    with zipfile.ZipFile(path) as apk:
        names = apk.namelist()
        if len(names) != len(set(names)):
            raise ValueError("duplicate APK archive entries")
        if "AndroidManifest.xml" not in names or "classes.dex" not in names:
            raise ValueError("missing Android manifest or DEX")
        # AAPT may add a version qualifier; inspect both bundled brand assets.
        for prefix, filename in (("mipmap-xxxhdpi", "ic_launcher.webp"),
                                 ("drawable-nodpi", "wifi_euy_logo.webp")):
            candidates = [n for n in names if n.startswith("res/" + prefix)
                          and n.rsplit("/", 1)[-1] == filename]
            if len(candidates) != 1:
                raise ValueError("missing or ambiguous brand resource: " + filename)
            icon = apk.read(candidates[0])
            if len(icon) < 30 or icon[:4] != b"RIFF" or icon[8:12] != b"WEBP":
                raise ValueError("invalid WebP brand resource: " + filename)
        print("WiFi Euy launcher and in-app logo assets present")
        native = [n for n in names if n.startswith("lib/") and n.endswith(".so")]
        radio = "lib/arm64-v8a/libwifi_radio.so"
        if mode == "radio":
            if radio not in native or "lib/arm64-v8a/libc++_shared.so" not in native:
                raise ValueError("missing ARM64 radio or C++ runtime")
            if any(not n.startswith("lib/arm64-v8a/") for n in native):
                raise ValueError("unexpected ABI in ARM64 radio lab")
            for n in native:
                with apk.open(n) as f:
                    header = f.read(20)
                if (len(header) < 20 or header[:4] != b"\x7fELF" or header[4:6] != b"\x02\x01"
                        or int.from_bytes(header[18:20], "little") != 183):
                    raise ValueError("not a little-endian AArch64 ELF: " + n)
        elif any(n.rsplit("/", 1)[-1] == "libwifi_radio.so" for n in native):
            raise ValueError("radio library present in diagnostic APK")
        if apk.testzip() is not None:
            raise ValueError("ZIP CRC failure")
    digest = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(block)
    print("APK packaging PASS:", mode, path)
    print("SHA256:", digest.hexdigest())

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["diagnostic", "radio"])
    parser.add_argument("apk", type=Path)
    args = parser.parse_args()
    try:
        inspect(args.apk, args.mode)
    except (OSError, ValueError, zipfile.BadZipFile) as e:
        parser.exit(1, f"APK packaging FAIL: {e}\n")

if __name__ == "__main__":
    main()
