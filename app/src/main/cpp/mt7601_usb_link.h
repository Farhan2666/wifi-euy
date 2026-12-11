// SPDX-License-Identifier: GPL-2.0-only
#pragma once
#include "mt7601_station_radio.h"
#include <libusb.h>
#include <thread>
#include <memory>
#include <mutex>

namespace wifi_euy::mt7601 {
// Linux v6.12 mt7601u/usb.h, usb.c, dma.c and tx.c.
// A single native claim owns control, MCU and packet endpoints. Never wrap
// a connection with outstanding Android UsbRequests or a Java-owned claim.
struct UsbPipes {
 uint8_t rx=0,mcu_in=0,mcu_out=0,be_out=0;
 uint16_t packet_size=0;
};
UsbPipes select_pipes(const libusb_config_descriptor& config);
class UsbLink final {
 int fd_=-1;
 libusb_context* ctx_=nullptr;
 libusb_device_handle* handle_=nullptr;
 bool claimed_=false;
 UsbPipes pipes_{};
 std::thread::id owner_=std::this_thread::get_id();
 std::atomic<bool> broken_{false};
 // Receive and owner transfers use distinct endpoints. No close until the
 // RX worker has returned. libusb synchronous calls own their event handling.
 std::mutex rx_mu_;
 void owner() const;
 void reset() noexcept;
public:
 explicit UsbLink(int permission_fd);
 ~UsbLink();
 UsbLink(const UsbLink&)=delete;
 UsbLink& operator=(const UsbLink&)=delete;
 const UsbPipes& pipes()const noexcept{return pipes_;}
 bool healthy()const noexcept{return !broken_.load();}
 uint32_t read_register(uint16_t reg);
 // Internal controller operations, not exposed to JNI or UI. The eventual
 // controller must retain the existing initialization/RF allowlists.
 int control(uint8_t type,uint8_t request,uint16_t value,uint16_t index,Bytes& bytes,unsigned timeout_ms);
 size_t mcu_send(const Bytes& bytes,unsigned timeout_ms);
 Bytes mcu_receive(unsigned timeout_ms);
 StationPort::Read receive_packet(Bytes& data,unsigned timeout_ms);
 size_t send_packet(const Bytes& data,unsigned timeout_ms);
 bool close()noexcept;
};
/**
 * Radio control stays with the sole owner and uses this same link. This
 * interface deliberately has no concrete implementation yet: passing
 * CI does not authorize RF. The eventual controller must validate firmware,
 * calibrated board, actual FCS/ACK behavior, enforce channel and temperature
 * limits, and disable hardware TX/RX on stop. No externally supplied flag
 * may substitute for real bench acceptance.
 */
class RadioControl {
public:
 virtual ~RadioControl()=default;
 virtual bool bench_ready()const noexcept=0;
 virtual bool prepare(UsbLink& link,uint8_t channel,const Mac& own,const Mac& ap)=0;
 virtual bool arm(UsbLink& link,const Mac& own,const Mac& ap,uint8_t wcid)=0;
 virtual bool stop(UsbLink& link)noexcept=0;
};
class UsbStationPort final:public StationPort {
 const int fd_;
 RadioControl& control_;
 std::unique_ptr<UsbLink> link_;
 bool attempted_=false,control_attempted_=false,prepared_=false,armed_=false,closed_=false,restored_=false;
 Mac own_{},ap_{};
public:
 UsbStationPort(int fd,RadioControl& c):fd_(fd),control_(c){}
 ~UsbStationPort()override{close();}
 bool capable()const noexcept override;
 bool prepare(uint8_t channel,const Mac& own,const Mac& ap)override;
 Read receive(Bytes& data,unsigned timeout_ms)override;
 bool arm(const Mac& own,const Mac& ap,uint8_t wcid)override;
 size_t send(const Bytes& packet,unsigned timeout_ms)override;
 bool close()noexcept override;
};
}
