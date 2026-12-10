# WiFi Euy — Android USB Wi-Fi Lab

**v0.12.0-alpha | Experimental USB diagnostics, radio and IPv4 VPN lab. Not a verified internet connection app.**

Goal: ordinary USB Wi-Fi dongle through USB-C OTG on stock Android/Redmi Note 8, no root, custom ROM, external server or subscription.

## Current capabilities
- Default diagnostic APK: USB enumeration, permission, descriptors and allowlisted read-only register probes. MT7601U (148f:7601) remains diagnostics-only; it cannot scan, associate or provide internet.
- Opt-in source-only ARM64 radio lab for candidate Realtek USB IDs 2357:012d, 0bda:b812, 0bda:b82c, with actual station capability checked in native code. IDs alone do not establish compatibility.
- Single-channel scan or bounded channel 1–11 sweep; selectable RSN candidates with SSID/BSSID/channel filled automatically. Manual path remains available. Scan candidates are not authenticated or guaranteed WPA2.
- WPA2-Personal/CCMP association, encrypted DHCP/ARP, optional local IPv4 VPN (45 seconds, 5 minutes or opt-in 30 minutes), DHCP renewal, gateway watchdog and optional VPN-bound HTTPS test.
- No persistent VPN, unrestricted reconnect, WPA3, IPv6, MT7601U radio implementation or confirmed physical internet. Pairwise rekey ends the session.

## Build
JDK 17, Gradle 8.7, Android SDK 35 (AGP 8.6.1). No Gradle wrapper in this repository.

```sh
bash scripts/test-core.sh
gradle --no-daemon :app:assembleDebug :app:lintDebug
```

Default APK: app/build/outputs/apk/debug/app-debug.apk. It is diagnostic-only. For a local source-only radio test install NDK 27.2.12479018 and CMake 3.22.1, then:

```sh
bash scripts/fetch-radio-deps.sh
gradle --no-daemon -PenableRadioLab=true :app:assembleDebug :app:lintDebug
```

Native binary distribution remains pending third-party licensing review. Do not treat CI as evidence of a working dongle. The native sweep baseline 047daf22e3dcfe39c696b0f701f52d48d9ea3f01 passed all CI. v0.10 recovery and protected pipeline CI passed at 826dbae29707bc1ec42e62a3f2d908bc509e0c6c. v0.11 soak-mode CI passed at 0831b7eac5f3df2aa6ae6b4503a4a980085d4964. MT7601 MCU and packaging CI passed at aacbab208fd594e70f4f606c871da14ce4522da7. v0.12 registry CI pending.

## Physical test and engineering notes
Follow [Redmi Note 8 acceptance checklist](docs/physical-test.md) and [USB sweep](docs/usb-sweep.md). Test only your own/authorized WPA2-CCMP AP, disable other uplinks, and record exact device/USB identity. No firmware flashing, forced kernel detach or root.
- [Radio lab](docs/radio-lab.md), [station](docs/station-lab.md), [network](docs/network-lab.md), [VPN](docs/vpn-lab.md), [session maintenance](docs/session-maintenance.md), [budget adapters](docs/budget-adapters.md).
- [Architecture](docs/architecture.md), [research](docs/resources.md). Earlier design notes may describe superseded experimental stages; this README is the current scope.

## v0.10 bounded recovery
Extended VPN mode optionally attempts up to two fresh associations after a classified post-connect transport failure, with the same USB adapter and AP, no extended session deadline. See [recovery notes](docs/recovery.md). No guaranteed kill switch or seamless connection.

## v0.11 soak test and timing
Optional 30-minute soak test (not validated), suspend-aware native timer, independent service watchdog, absolute session budget across retries, and TUN byte/packet/open-duration counters. Default remains 45 seconds. Use short tests first. See [soak test notes](docs/soak-test.md).

## Budget chipset and local radio APK
See [MT7601U port milestone](docs/mt7601-port.md). MT7601U remains diagnostic-only. For a local test build after installing the required SDK tools, run `bash scripts/build-radio-local.sh` in a Bash environment. This checks Java tests, pinned sources, native build/lint and APK packaging; it prints SHA-256 and copies the APK under app/build/local-radio. It does not install or upload an APK. See [distribution review](docs/distribution-review.md) before redistribution.

## v0.12 multi-chipset registry
Recognize additional exact USB IDs for inexpensive dongles, including RTL8188EU/FU, RTL8192 variants and MediaTek/Ralink families. Read-only diagnostics for selected 8188 IDs; ambiguous or unknown IDs remain descriptor-only. Radio allowlist unchanged. See [adapter registry](docs/adapter-registry.md). No newly enabled internet adapter.
