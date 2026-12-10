# v0.5 IPv4 VPN lab (source-only)
The diagnostic APK remains unchanged in capability; its manifest disables the VPN service when enableRadioLab is false. The opt-in ARM64 native build adds a user-consented Android VpnService short foreground service, started from the WPA2 dialog only with the VPN checkbox. It establishes a nonblocking TUN only after the selected USB radio authenticates and receives a DHCP lease, valid DNS and gateway ARP reply. No socket-based tunnel, external server or internal-WiFi/cellular socket fallback. Android supplies TCP/IP; a native IPv4 bridge routes off-link traffic to the learned gateway and resolves on-link unicast neighbors by bounded ARP. It validates IPv4 header checksum, source/destination and link address, rejects unsupported broadcast/multicast and answers ARP for its lease. IPv6 is not routed. Per-packet data is not logged or persisted. Foreground service holds credentials in memory only, wipes explicit password buffers and closes TUN on cancel/revoke/detach/timeout. No always-on support. The app's ordinary OS network routing may resume after VPN close; disable WiFi and cellular before any internet test. Do not use with sensitive apps during this experiment.

The native link aborts on pairwise rekey/unexpected key change, DHCP expiry margin, conflict, loss or timeout. No DHCP renewal, roaming, IPv6, persistent VPN, congestion control optimization or guaranteed cleanup of stalled USB vendor calls. VPN session limited to <=45 s and foreground test limited to 90 s. Radio cleanup can outlast VPN closure. The OS may refuse a VPN with no standard underlying network on certain Android/MIUI versions; this must be tested. New bridge vectors exercise routes, ARP, packet checks and timeout. Android TUN behavior and external HTTPS are not proven by CI. Build with scripts/fetch-radio-deps.sh and gradle -PenableRadioLab=true :app:assembleDebug. Do not distribute combined APK until license review. Physical acceptance: all other uplinks off, scan exact BSSID, authenticate, DHCP/ARP, open VPN, visit HTTPS site, inspect router-side adapter MAC traffic, stop and unplug, confirm VPN removed. No claim of internet until proven.

## v0.6 hardening
Authenticated pairwise-encrypted EAPOL group-key exchange now goes through
upstream StationSm. Reply is encrypted using the live PTK, then GTK state
updates only on a new generation; same-key generation changes fail closed.
PTK PN and replay counters never reset on GTK update. Upstream fixture
tests use independent OpenSSL AP and Mbed TLS station, including MIC
tamper, replay, encrypted group reply and pairwise refusal.
Pairwise rekey requires fresh nonce support; session still stops on it.
A separate main-thread completion handler prevents stale VPN cleanup
from racing a fresh request; underlying networks explicitly empty.
45-second IPv4 lab limit remains. Real MIUI behavior is unverified.
