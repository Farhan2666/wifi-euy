# RTL8188EU/FU budget driver investigation

Linux v6.12 references:
- https://github.com/torvalds/linux/blob/v6.12/drivers/net/wireless/realtek/rtl8xxxu/8188e.c
- https://github.com/torvalds/linux/blob/v6.12/drivers/net/wireless/realtek/rtl8xxxu/8188f.c
- https://github.com/torvalds/linux/blob/v6.12/drivers/net/wireless/realtek/rtl8xxxu/rtl8xxxu.h
- https://github.com/torvalds/linux/blob/v6.12/drivers/net/wireless/realtek/rtl8xxxu/core.c

The EU variant selects rtl8xxxu_parse_rxdesc16, FU selects rtl8xxxu_parse_rxdesc24. Despite their names, both structures are 24 bytes in this source revision. EU uses 128-byte segment alignment and packet count; FU uses 8-byte alignment and a different report bit. Added a separate bounded offline parser for synthetic complete USB transfers: driver-info length and shift, report/CRC/ICV/security filtering, optional explicitly configured CRC32/FCS validation, strict bounds and existing public beacon candidate catalog. No application payload capture, no auto-detection from an aggregate, no live RX. The parser deliberately refuses unknown count and unexpected tail, pending real USB traces; firmware/driver settings may affect FCS/padding/count.

For future live driver: verify exact silicon and revision, power sequence, firmware, EEPROM/efuse, RF and regulatory setup, USB endpoints, ACK-capable station TX, RX descriptor/FCS behavior on real hardware. Linux mac80211 dependencies cannot run unchanged inside Android. Do not feed these chips into the existing RTL8822B radio lab. WPA2/DHCP/IPv4 engine is reusable after verified transport, not proof of compatibility.

Registry commit 4ecb19c49ef503600740189a680fc1af7d1414d0 adds candidate identification/selected read-only SYS_CFG diagnostics. New codec test CI pending. No real RTL8188EU/FU scanning, association or internet available.
