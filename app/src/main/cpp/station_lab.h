// SPDX-License-Identifier: GPL-2.0-only
#pragma once
#include "station_crypto.h"
#include "IRadio.h"
#include "net_lab.h"
#include "station_radio.h"
#include <string>
#include <functional>
namespace wifi_euy {
// Methods are invoked by the station's single owner, not the radio RX callback.
struct TunPort {
 virtual ~TunPort()=default;
 virtual uint32_t duration_ms()=0;
 // Owner reports a recoverable transport failure only after closing TUN and restoring radio identity.
 virtual void mark_retryable()=0;
 virtual bool open(const net::Offer& lease)=0;
 virtual net::Bytes read()=0;
 virtual bool write(const net::Bytes& packet)=0;
 virtual bool stopped()=0;
 virtual void close() noexcept=0;
};
namespace mt7601 {class StationPort; enum class Fcs;}
std::string join_station(StationRadio& radio,uint8_t channel,const std::string& ssid,
                         const std::array<uint8_t,6>& target,const char* password,TunPort* tun=nullptr);
// Internal integration seam, not an Android/JNI entry or hardware capability.
std::string join_mt7601(mt7601::StationPort& port,mt7601::Fcs fcs,uint8_t channel,
                        const std::array<uint8_t,6>& own,const std::string& ssid,
                        const std::array<uint8_t,6>& target,const char* password,TunPort* tun=nullptr);
std::string join_test(IRadio& radio,uint8_t channel,const std::string& ssid,
                      const std::array<uint8_t,6>& target,const char* password,TunPort* tun=nullptr);
}
