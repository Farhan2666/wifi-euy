// SPDX-License-Identifier: GPL-2.0-only
#pragma once
#include "station_crypto.h"
#include "IRadio.h"
#include "net_lab.h"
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
// Chipset-neutral station MPDU boundary. Backends must deliver complete
// FCS-stripped raw 802.11 MPDUs with hardware crypto disabled, never a
// hardware-decrypted payload. start_rx blocks until stop_rx completes.
// stop_rx must be safe from the owner thread even if start_rx is entering.
// A successful send_mpdu means local transport acceptance, not an RF ACK.
struct StationRadio {
 using Rx=std::function<void(const uint8_t*,size_t)>;
 virtual ~StationRadio()=default;
 virtual bool station_supported()=0;
 virtual void prepare(uint8_t channel)=0;
 virtual bool permanent_mac(std::array<uint8_t,6>& own)=0;
 virtual void start_rx(const Rx& rx)=0;
 virtual void stop_rx()=0;
 virtual bool arm(const std::array<uint8_t,6>& own,const std::array<uint8_t,6>& ap)=0;
 virtual bool clear()=0;
 virtual bool send_mpdu(const net::Bytes& frame)=0;
};
std::string join_station(StationRadio& radio,uint8_t channel,const std::string& ssid,
                         const std::array<uint8_t,6>& target,const char* password,TunPort* tun=nullptr);
std::string join_test(IRadio& radio,uint8_t channel,const std::string& ssid,
                      const std::array<uint8_t,6>& target,const char* password,TunPort* tun=nullptr);
}
