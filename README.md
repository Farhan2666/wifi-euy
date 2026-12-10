# WiFi Euy — Android USB Wi-Fi Lab

**v0.8.0-alpha | USB diagnostics + opt-in radio/station lab, not an internet connection app.**

Goal: use an ordinary PC USB Wi-Fi adapter on a Redmi Note 8 via USB-C OTG, on stock Android without root. No ESP32, firmware modification, server, or subscription.

## Implemented

- Native Android activity (Java), USB host device enumeration, user-granted USB access.
- Display of VID/PID, interfaces and endpoint descriptors.
- Experimental, read-only Realtek SYS_CFG probe (three reads, one-second timeout each) **only** for candidate Archer T2U Plus USB ID `2357:0120`. Other IDs are descriptor-only, even if the chipset looks similar. IDs are not proof of the actual silicon. No forced kernel-driver detach, firmware upload, register writes, or radio transmission.
- Offline 802.11 beacon/probe-response parser, tested on synthetic frames; not connected to a radio yet.
- Copyable diagnostics; no internet permission or VPN service in this version.

## Radio lab (source-only)

See [native integration and pinned station-mode research](docs/radio-lab.md). A local opt-in ARM64 build uses Devourer via JNI/libusb for a passive scan; the default APK remains diagnostic-only. RTL8822BU/RTL8812BU is the new priority for station-mode testing. See [WPA2 station lab](docs/station-lab.md) for the new scoped association experiment. Native support is currently limited to RTL8822B family. No Android radio/hardware test yet.

## Build and test

Use Android Studio with JDK 17, Android SDK 35, and Gradle 8.7 / Android Gradle Plugin 8.6.1. This source archive does not contain a Gradle wrapper. With Gradle 8.7 installed:

```sh
bash scripts/test-core.sh
gradle :app:assembleDebug :app:lintDebug
```

APK output (after a successful build): `app/build/outputs/apk/debug/app-debug.apk`.
GitHub Actions workflow also runs these tests and builds/uploads a debug APK artifact. CI run #4 (48542956114) passed and published the v0.1.2 diagnostic APK. v0.2 CI is not yet verified. No physical testing.

## Test on a Redmi Note 8

1. Install a successfully built debug APK. Open WiFi Euy.
2. Plug in an OTG adapter and test first with a known working USB device if necessary. Then plug in a compatible Wi-Fi dongle. Check the exact USB ID, not just the retail model name.
3. Tap the device and grant the USB permission. Copy the diagnostic result.
4. If enumeration or opening fails, try another OTG cable, check power, and try a compliant powered hub if needed. Do not modify the phone's firmware to troubleshoot this alpha.
5. Repeat attach/detach, permission denial, and retry. A stable register read establishes only limited USB communication; it does not demonstrate radio initialization or internet.

## Remaining engineering milestones

See [technical plan](docs/architecture.md) and [upstream resources](docs/resources.md). The native passive scan integration is experimental and unverified on hardware. The WPA2 association experiment is implemented but unverified. Protected traffic forwarding, DHCP, network bridge and VPN remain unimplemented. The project is independent from Mirror Euy.

## v0.4 network lab
See [encrypted DHCP/ARP experiment](docs/network-lab.md). The source-only native lab now attempts DHCP and gateway ARP over software CCMP, then disconnects. No persistent IP stack or VPN. Latest diagnostic and radio CI are independently tracked.

## v0.5 VPN lab
See [temporary IPv4 VPN](docs/vpn-lab.md) and [budget adapters](docs/budget-adapters.md). Source-only native build adds an optional bounded VPN bridge after WPA2/DHCP/ARP. Native v0.4 CI passed; v0.5 CI and hardware testing pending. No verified internet or distribution-ready native APK.

## v0.6
GTK group rekey in the bounded VPN lab, encrypted-reply host fixture, safer VPN cleanup and read-only MT7601U chipset diagnostic. MT7601U still cannot carry traffic; native RTL8822B support remains experimental. See docs/budget-adapters.md and docs/vpn-lab.md.

## v0.7
Opt-in HTTPS probe explicitly bound to the VPN network and USB IP, with live TUN counters, isolation checks, no fallback and no cleartext traffic. See [physical acceptance checklist](docs/physical-test.md). v0.6 Android and host CI passed; v0.7 CI pending. No actual USB radio/Internet verification yet.

## v0.8
Optional 5-minute USB VPN lab, DHCP renewal/rebinding, gateway heartbeat, fail-closed link and lease watchdogs. See [session maintenance](docs/session-maintenance.md). All v0.7 CI passed, v0.8 not yet verified. Actual phone/adapter and internet acceptance remain pending.
