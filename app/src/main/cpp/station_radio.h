// SPDX-License-Identifier: GPL-2.0-only
#pragma once
#include "net_lab.h"
#include <functional>
#include <cstddef>
namespace wifi_euy {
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
}
