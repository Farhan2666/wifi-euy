// SPDX-License-Identifier: GPL-2.0-only
#pragma once
#include "station_crypto.h"
#include "IRadio.h"
#include <string>
namespace wifi_euy {
std::string join_test(IRadio& radio,uint8_t channel,const std::string& ssid,
                      const std::array<uint8_t,6>& target,const char* password);
}
