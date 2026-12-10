# v0.3 WPA2 station lab
Native build now limits support to RTL8822B-family USB IDs 2357:012d, 0bda:b812 and 0bda:b82c. Runtime Devourer station_mode_ok is mandatory. RTL8821AU remains USB diagnostic only: Jaguar1 failed to compile on NDK 27 because of std::jthread/stop_token.

The source-only ARM64 build adds a short WPA2-PSK/CCMP association attempt on one channel (1–11). The user must specify exact SSID and BSSID of an authorized AP and enter the passphrase. It uses upstream StationSm, BssTable, RadiotapBuilder and SetStationIdentity, with Mbed TLS crypto primitives pinned at 82e69999f91126589a28b70dd75b69fbcabe2711 (3.6.8; framework gitlink pinned by upstream). Uses /dev/urandom for a fresh station nonce. No password persistence, telemetry, or external server. Java byte buffers and native password/nonce buffers are wiped on exit; OS/VM copies cannot be guaranteed erased.

The RX callback only queues management and unprotected EAPOL frames relevant to the selected AP; one bounded queue, protocol processing on caller thread, no USB operations under RX queue lock. Local key install and final TX submission do not prove AP acceptance; test leaves AP and restores radio station identity. No persistent connection, protected data path, rekey handling after the initial exchange, DHCP, VPN, or internet yet. Driver bring-up and stop may exceed the test duration if USB stalls. Run only on owned or authorized hardware.

CI builds and tests upstream WPA2 vectors and a separate Mbed TLS provider harness (IEEE PMK, RFC3394 unwrap, RFC2202 HMAC, CCM rejection and StationSm). All newly added code requires CI verification; physical testing is required before trusting station mode.

GPL-2.0-only integration source uses Devourer. Mbed TLS offers GPL-2.0-or-later OR Apache-2.0; select a GPL-compatible option for combined source. Do not distribute the native binary until complete corresponding source and firmware license review. The diagnostic APK has no native dependency.
