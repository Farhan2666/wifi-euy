# Native APK distribution review — incomplete, not release approval

Reviewed pinned upstream license texts and the actual enabled Android CMake targets. Source links are for inspection; no additional firmware blob or prebuilt native library is published by this change.

| Component | Pinned source / license evidence | Open work |
| --- | --- | --- |
| Devourer | OpenIPC/devourer ae18ffe12653ba88b12427f1c162c457606a4bef, LICENSE GPL v2 | Preserve notices and provide complete corresponding source/build material for distribution. |
| libusb | libusb/libusb 15a7ebb4d426c5ce196684347d2b7cafad862626, COPYING LGPL v2.1; presently STATIC in CMake | Review LGPL requirements for combined distribution, including relinking or permissible alternative; a source link alone is insufficient. |
| Mbed TLS | Mbed-TLS/mbedtls 82e69999f91126589a28b70dd75b69fbcabe2711, LICENSE dual Apache-2.0 OR GPL-2.0-or-later unless specified otherwise | Use the compatible GPL option for a GPLv2 combined work if authorized; review exceptions, third-party code and framework submodule. |
| RTL8822B firmware / PHY tables | Devourer hal/hal8822b_fw.c, hal/phydm/rtl8822b/Hal8822b_PhyTables.c reference OpenHD/rtl88x2bu extraction. OpenHD master hal/rtl8822b/hal8822b_fw.c has Realtek copyright 2012–2017 and GPLv2 notice. | Exact extraction provenance/version/hash, retained notices, firmware/source rights and tables need verification; a GPL header on an upstream container is not a complete provenance analysis. |
| MT7601U | Linux v6.12 driver files GPL-2.0-only; offline transport parser marked GPL-2.0-only; separate linux-firmware MediaTek/Ralink license for mt7601u.bin | Firmware not included. Review separate license before bundling, verify approved image and hardware. |
| WiFi Euy | Native files include GPL-2.0-only identifiers; Java and full app licensing not yet expressly chosen by owner. AndroidX and build dependencies also need inventory. | Obtain owner license decision; ensure no incompatible combination; include license/copyright notices and source delivery. No blanket relicense performed. |

Pinned references:
- https://github.com/OpenIPC/devourer/blob/ae18ffe12653ba88b12427f1c162c457606a4bef/LICENSE
- https://github.com/libusb/libusb/blob/15a7ebb4d426c5ce196684347d2b7cafad862626/COPYING
- https://github.com/Mbed-TLS/mbedtls/blob/82e69999f91126589a28b70dd75b69fbcabe2711/LICENSE
- https://github.com/OpenIPC/devourer/blob/ae18ffe12653ba88b12427f1c162c457606a4bef/hal/hal8822b_fw.c
- https://github.com/OpenHD/rtl88x2bu/blob/master/hal/rtl8822b/hal8822b_fw.c (moving branch; provenance not locked)
- https://github.com/torvalds/linux/tree/v6.12/drivers/net/wireless/mediatek/mt7601u

## Local build path
Run bash scripts/build-radio-local.sh on a development computer with JDK17, Gradle8.7, Android SDK35, NDK27.2.12479018 and CMake3.22.1 configured. The script uses pinned source fetch and compile, local debug APK only. The CI packaging check distinguishes diagnostic from ARM64 radio packages, verifies AArch64 ELF headers, ZIP integrity and prints SHA-256. These checks do not prove signature trust, license compliance, firmware compatibility or live internet. Do not redistribute combined APK until the rights/notice/source obligations are addressed. Diagnostic build remains distinct and should also undergo license review for the new GPL-marked MT7601 transport code.
