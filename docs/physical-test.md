# Physical acceptance checklist — Redmi Note 8
Status: NOT RUN. Do not mark pass based on build CI. No adapter has been verified on the phone.
 
## Setup
Use source-only ARM64 lab build (README and docs/vpn-lab.md). The default diagnostic APK cannot scan/join/VPN. Confirm Android/MIUI version, ARM64 OS, USB host, supported candidate VID:PID (2357:012d, 0bda:b812, 0bda:b82c), exact chipset and adapter revision. MT7601U 148f:7601 is read-only diagnostic, not a radio driver. Use compliant USB-C OTG; if power is insufficient, test a compliant powered hub. No root or firmware flashing. Native binary distribution pending license review.

Use your own WPA2-Personal/CCMP AP, 2.4 GHz channel 1–11, with DHCP/DNS. Disable cellular data, internal Wi-Fi and other Internet uplinks. Do not use this test for sensitive apps or while an existing VPN is required. Have a second device for router observations.

## Gate log
| Gate | Evidence required | Status |
|---|---|---|
| USB permission | actual VID:PID, descriptors, grant, deny, unplug/reconnect | NOT RUN |
| Native scan | expected BSSID/channel from known AP, no internal Wi-Fi scan | NOT RUN |
| Association | AP reports real adapter station MAC, WPA2 succeeds, wrong passphrase fails | NOT RUN |
| DHCP/ARP | router lease matches app, gateway MAC returned | NOT RUN |
| Android TUN | explicit VPN consent and active interface using USB lease | NOT RUN |
| End-to-end | opt-in example.com HTTPS result plus two-way TUN counters, other uplinks disabled, router observes matching adapter traffic | NOT RUN |
| Failure behavior | detach, revoke VPN, AP off, incorrect password, timeout, no false connected label | NOT RUN |
| Recovery | close VPN, reconnect adapter, repeat five times without leaked USB handles | NOT RUN |
| Sustained stability | 30 min under traffic, rekeys, renewal, heat/power, packet loss, throughput | NOT RUN: v0.11 adds optional 30-min soak; test 45 s and 5 min first, then short lease, AP disconnect, screen off, USB detach, temperature/power and stop |

Record commit SHA, Android/MIUI, phone model, dongle USB ID, channel, power setup, and exact failure stage. Redact SSID/BSSID, MAC and local IP if sharing publicly; never share password. Verify router traffic and disable other uplinks before any HTTPS success claim. A bound HTTPS response is evidence, not a guarantee of routing for every app. No ordinary socket fallback is present.

## v0.9 scan UI acceptance
In native build, verify sweep finds an authorized AP on several different channels, displays candidate BSSID/channel, and fills the correct immutable SSID/BSSID. Exercise hidden/unsupported AP, empty scan, scan expiry, detach before selection and detach before submit. Confirm existing single-channel manual test still works. Default diagnostic APK must not expose scan or join controls. No gate marked pass without physical evidence.

## v0.10 bounded recovery acceptance (NOT RUN)
With only USB uplink, opt in to 5-minute VPN and recovery. Simulate gateway loss long enough for heartbeat timeout, restore gateway, verify new association/keys/DHCP and same BSSID, then test 2-attempt cap and original deadline. User stop, permission revoke, USB detach, incorrect password, changed gateway MAC and crypto failures must not trigger a retry. Verify Android may resume ordinary routes while TUN is closed. No sensitive traffic during lab.

## v0.11 soak acceptance
After short sessions pass, choose optional 30-minute mode on the authorized AP. Record TUN packet/byte counts, elapsed open duration, DHCP renewal and heartbeat counters, reconnect count, heat/power and any loss. Suspend/wake the phone and verify expired lease/session cannot continue. Test stop and USB removal while native activity is blocked. Watchdog callbacks depend on Android scheduling; no guaranteed hardware cleanup deadline. TUN counters alone do not prove RF throughput or internet.
