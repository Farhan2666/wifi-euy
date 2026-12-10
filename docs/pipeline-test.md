# Protected network pipeline (host integration fixture)

v0.10 baseline: all CI passed at df2dac0b20d872c248474234120bd950a5383d3c (diagnostic run 48604765961, radio/ARM64 run 48604765866). New pipeline CI pending.

The fixture connects pinned upstream StationSm to its synthetic AP with independent OpenSSL AP and Mbed TLS station crypto providers. It exercises actual WPA2 four-way handshake, pairwise CCMP Ethernet encapsulation/decryption, DHCP DISCOVER/OFFER/REQUEST/ACK, three ARP conflict probes, gateway ARP resolution, two-way synthetic TUN UDP packet forwarding, DHCP T1 renewal, and gateway heartbeat. It verifies exact plaintext round trips, strictly increasing station packet numbers, MIC tampering, replay, wrong DHCP transaction and wrong destination. Other host suites cover GTK rekey, expiry and retransmission.

No actual radio, Android framework, USB transfers, kernel TUN, DNS, real internet or real access point. No claim of hardware success or throughput. This change is tests-only; the 45-second/5-minute session limits, allowlisted Realtek IDs, source-only driver and diagnostic-only MT7601U are unchanged.
