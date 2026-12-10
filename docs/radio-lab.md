# Radio lab v0.2 — first native integration
Pinned upstream: OpenIPC/devourer ae18ffe12653ba88b12427f1c162c457606a4bef
and libusb 15a7ebb4d426c5ce196684347d2b7cafad862626 (v1.0.29).

## Important discovery and changed adapter recommendation
The pinned Devourer revision contains src/sta/ and tests/sta_client.cpp
(scan, association, WPA2-PSK, CCMP and Linux TAP). Its tests document actual
station-mode hardware gates on RTL8812BU (8822B die), RTL8812CU (8822C)
and MT7612U. RTL8821AU was not validated by those tests. The phone project
will prioritize the 8822B family; candidate TP-Link Archer T3U 2357:012d
must be verified by actual USB ID and GetAdapterCaps().station_mode_ok
before using station mode. No guarantee for any retail revision.
See https://github.com/OpenIPC/devourer/blob/ae18ffe12653ba88b12427f1c162c457606a4bef/tests/sta_client.cpp
and https://github.com/OpenIPC/devourer/blob/ae18ffe12653ba88b12427f1c162c457606a4bef/tests/sta_client_onair.sh .

## This revision
Android obtains the USB permission and opens the device. JNI duplicates
the file descriptor, initializes libusb with device discovery disabled,
wraps the permitted fd, claims interface 0 without forced detach/reset,
constructs the pinned Devourer radio and calls its RX-only Init on one
channel (1–11, 20 MHz). A stop request is issued after 12 s; the driver
must return before handles close. Bring-up failure or a stalled vendor
operation can exceed that time; no wall-clock guarantee until hardware
tests. Only beacon/probe-response frames are kept, bounded at 128 BSSIDs;
FCS and bad frames are filtered, and Java renders a de-duplicated summary.
No arbitrary payload capture, TX, deauthentication, Wi-Fi password storage,
VPN or phone-network fallback is implemented. Empty scans are not success.
A session is exclusive within the process. Radio data is not transmitted
outside the phone by the app.

## Source-only build
Default debug APK stays independent of Devourer.
For a local lab build (JDK17, SDK35, NDK27.2.12479018, CMake3.22.1,
host pkg-config, Gradle8.7):
    bash scripts/fetch-radio-deps.sh
    gradle -PenableRadioLab=true :app:assembleDebug
The native build is opt-in and arm64 only, including Redmi Note 8's
expected architecture. Do not distribute the combined binary until GPL-2.0
source obligations and firmware license terms are resolved. CI compiles
it but does not publish it. No third-party driver files are vendored.
CI runs the upstream BSS, frame, supplicant, association and CCMP tests
with host OpenSSL, separate from Android NDK compile. These prove protocol
vectors, not connection on Android. Upstream station integration uses a
privileged Linux TAP; Android needs an in-process Ethernet/IP bridge to
VpnService TUN, not a port of that privileged TAP code.

## Next gates
1. Verify opt-in Android native build and load.
2. Physical attach/scan on target phone; verify chipset/caps and known AP.
3. Port the upstream station state machine and crypto provider; join only
   authorized network, fail closed without station capability, test rekeys.
4. Implement Ethernet/IPv4 bridge, DHCP/ARP/DNS and audited IP/TUN path,
   with IPv6 treatment. Validate HTTPS with internal WiFi and cellular off.
5. Teardown/reconnect, throughput, thermals, release license review.

## v0.3 update
See station-lab.md. The radio lab now excludes Jaguar1 because its NDK 27 build failed on jthread/stop_token; T2U Plus is diagnostic-only. The native station lab uses the pinned Mbed TLS source.
