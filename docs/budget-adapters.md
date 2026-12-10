# Budget hardware
Current native allowlist: 2357:012d, 0bda:b812, 0bda:b82c; real chip and station_mode_ok must be verified. RTL8822BU/RTL8812BU is the target. T3U V1 is a candidate only; retail revisions can differ. Cheap 150/300 Mbps USB adapters (including MT7601) are not supported by the pinned Devourer build. A Linux kernel module alone does not solve stock Android userspace station mode. Do not buy a cheap unknown chipset expecting internet. Future investigation: dedicated userspace port of low-cost chipsets, firmware license, USB power and station support; keep these separate from passing RTL8822B CI. No compatibility promise for any adapter until real Android hardware test.

## v0.6 MT7601 diagnostic
Exact USB ID 148f:7601 only: read-only vendor request 0xc0/7, wValue=0,
wIndex=0x0000 (ASIC) and 0x1000 (MAC), 4 bytes LE, 3 repeat pairs after
normal USB permission and interface claim. Verify ASIC upper 16 bits 0x7601.
Cold device can fail; no firmware, write, reset, RX, TX or network code.
Other MT7601 variants remain descriptor-only. Source reference Linux v6.12:
https://github.com/torvalds/linux/blob/v6.12/drivers/net/wireless/mediatek/mt7601u/usb.c
https://github.com/torvalds/linux/blob/v6.12/drivers/net/wireless/mediatek/mt7601u/usb.h
https://github.com/torvalds/linux/blob/v6.12/drivers/net/wireless/mediatek/mt7601u/regs.h
MediaTek MT7601U is a 2.4 GHz Wi-Fi 4 USB 2.0 chipset, marketed up to 150 Mbps PHY.
No verified complete stock-Android userspace station implementation found.
A real port still requires hardware initialization, firmware, MCU/EEPROM,
RF/calibration, descriptors, RX/TX and hardware ACK; Linux mac80211 kernel
driver cannot just be loaded into an Android app. Devourer MT7610U is a
different RX-only chipset; MT7612U is different again. Do not buy MT7601
expecting working WiFi Euy internet.

## MT7601U userspace transport foundation
Implemented offline firmware structure validation, USB bulk pipe layout inspection (2 IN/6 OUT in descriptor order), and bounded aggregated RX descriptor parsing into existing passive beacon catalog. See mt7601-port.md. Only endpoint inspection is connected to live diagnostics; no firmware loading or bulk RX yet. This is not an operational driver.
