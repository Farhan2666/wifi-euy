# WiFi Euy — Android USB Wi-Fi Lab

**v0.1.1-alpha | Diagnostic prototype, not an internet connection app.**

Goal: use an ordinary PC USB Wi-Fi adapter on a Redmi Note 8 via USB-C OTG, on stock Android without root. No ESP32, firmware modification, server, or subscription.

## Implemented

- Native Android activity (Java), USB host device enumeration, user-granted USB access.
- Display of VID/PID, interfaces and endpoint descriptors.
- Experimental, read-only Realtek SYS_CFG probe (three reads, one-second timeout each) **only** for candidate Archer T2U Plus USB ID `2357:0120`. Other IDs are descriptor-only, even if the chipset looks similar. IDs are not proof of the actual silicon. No forced kernel-driver detach, firmware upload, register writes, or radio transmission.
- Offline 802.11 beacon/probe-response parser, tested on synthetic frames; not connected to a radio yet.
- Copyable diagnostics; no internet permission or VPN service in this version.

## Build and test

Use Android Studio with JDK 17, Android SDK 35, and Gradle 8.7 / Android Gradle Plugin 8.6.1. This source archive does not contain a Gradle wrapper. With Gradle 8.7 installed:

```sh
bash scripts/test-core.sh
gradle :app:assembleDebug :app:lintDebug
```

APK output (after a successful build): `app/build/outputs/apk/debug/app-debug.apk`.
GitHub Actions workflow also runs these tests and builds/uploads a debug APK artifact. CI run #2 compiled Java, passed core tests and assembled the debug APK, but failed lint before artifact upload. This patch fixes the reported API-level issue and raises minSdk to 24; the new run is pending verification. Physical installation and hardware testing are still pending.

## Test on a Redmi Note 8

1. Install a successfully built debug APK. Open WiFi Euy.
2. Plug in an OTG adapter and test first with a known working USB device if necessary. Then plug in a compatible Wi-Fi dongle. Check the exact USB ID, not just the retail model name.
3. Tap the device and grant the USB permission. Copy the diagnostic result.
4. If enumeration or opening fails, try another OTG cable, check power, and try a compliant powered hub if needed. Do not modify the phone's firmware to troubleshoot this alpha.
5. Repeat attach/detach, permission denial, and retry. A stable register read establishes only limited USB communication; it does not demonstrate radio initialization or internet.

## Remaining engineering milestones

See [technical plan](docs/architecture.md) and [upstream resources](docs/resources.md). No station-mode driver, live scan, WPA2 handshake, DHCP, network bridge or VPN forwarding is implemented yet. The project is independent from Mirror Euy.
