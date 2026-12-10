# Architecture and acceptance gates
Target: stock Redmi Note 8 (ginkgo), no root, ordinary USB Wi-Fi adapter. Exact MIUI and power budget unknown. Current station candidate is the RTL8822B family (e.g. T3U 2357:012d, verify revision and station capability). T2U Plus 2357:0120 remains diagnostic-only after Jaguar1 native compiler failure. See radio-lab.md.

1. USB control-plane: enumerate, request permission, open, claim without force, repeated read-only register access. Physical test pending.
2. Radio: review Devourer licensing and pin commit; build Android NDK backend, wrap duplicated Android USB descriptor using libusb, validate ownership and cleanup. Confirm chipset and receive live beacons on authorized test AP.
3. Station: implement infrastructure association and WPA2-Personal with audited crypto/supplicant path, replay/rekey handling, link recovery. AP-mode code is not station mode.
4. IP: DHCP, ARP, DNS, HTTPS over USB with cellular/internal Wi-Fi disabled; no false fallback.
5. VPN: connect TUN to working USB IP path, route only after link ready, avoid loops, handle IPv6 explicitly, foreground service, detach/revocation teardown.
6. Release: test speed, latency, temperature, power, reconnect and 30-minute stability. Review licensing before distribution.

Native passive radio integration has been written but not yet compiled/tested on hardware. The v0.3 short station association experiment uses upstream StationSm and Mbed TLS, but has no data plane. IP and VPN milestones remain open.

## v0.4
The short station lab now attempts encrypted DHCP and ARP conflict/gateway checks (see network-lab.md), with no persistent link or Android routing. Build and physical validation pending.

## v0.5
Temporary IPv4-only VPN via Android TUN, userspace Ethernet/ARP bridge, software CCMP, USB radio. The native build is opt-in. No persistent link or verified end-to-end internet; rekeys terminate the lab.

## v0.7
v0.5 and v0.6 ARM64 and host builds passed. Add opt-in bound HTTPS evidence and explicit physical gates (physical-test.md). No hardware/Internet acceptance yet; 45-second IPv4 lab remains limited, pairwise rekey/lease renewal unsupported.

## v0.8
Bounded 5-minute opt-in sessions, DHCP T1/T2 maintenance, gateway watchdog and elapsed-time shutdown. v0.7 CI passed; new code and physical acceptance pending. Full pairwise rekey, automatic recovery and MT7601 radio are not implemented.
