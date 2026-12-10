#include "station_crypto.h"
#include <algorithm>
#include <array>
#include <cstdio>
#include <stdexcept>
#include <vector>
#include "sta/StationSm.h"
using wifi_euy::StationCrypto;
std::vector<uint8_t> hex(const char* s){std::vector<uint8_t> v;for(;*s;s+=2){unsigned x;if(sscanf(s,"%2x",&x)!=1)throw std::runtime_error("hex");v.push_back(x);}return v;}
void check(bool p,const char* label){if(!p)throw std::runtime_error(label);std::printf("PASS %s\n",label);}
int main(){
 StationCrypto c;uint8_t out[32]{};
 auto expect=hex("f42c6fc52df0ebef9ebb4b90b38a5f902e83fe1b135a70e23aed762e9710a12e");
 check(c.pbkdf2_sha1("password",reinterpret_cast<const uint8_t*>("IEEE"),4,4096,out,32)&&std::equal(expect.begin(),expect.end(),out),"IEEE WPA2 PMK");
 auto key=hex("000102030405060708090a0b0c0d0e0f"),wrapped=hex("1fa68b0a8112b447aef34bd8fb5a7b829d3e862371d2cfe5"),plain=hex("00112233445566778899aabbccddeeff");
 check(c.aes_key_unwrap(key.data(),key.size(),wrapped.data(),wrapped.size(),out)&&std::equal(plain.begin(),plain.end(),out),"RFC3394 unwrap");wrapped[0]^=1;
 check(!c.aes_key_unwrap(key.data(),key.size(),wrapped.data(),wrapped.size(),out),"reject corrupt wrap");
 auto hk=hex("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b"),hm=hex("b617318655057264e28bc0b6fb378c8ef146be00");
 check(c.hmac_sha1(hk.data(),hk.size(),reinterpret_cast<const uint8_t*>("Hi There"),8,out)&&std::equal(hm.begin(),hm.end(),out),"RFC2202 HMAC-SHA1");
 std::array<uint8_t,13> nonce{};std::array<uint8_t,8> tag{};std::array<uint8_t,16> enc{},dec{};
 check(c.aes_ccm(true,key.data(),nonce.data(),nullptr,0,plain.data(),plain.size(),enc.data(),tag.data()),"CCM encrypt");
 check(c.aes_ccm(false,key.data(),nonce.data(),nullptr,0,enc.data(),enc.size(),dec.data(),tag.data())&&std::equal(plain.begin(),plain.end(),dec.begin()),"CCM decrypt");
 tag[0]^=1;check(!c.aes_ccm(false,key.data(),nonce.data(),nullptr,0,enc.data(),enc.size(),dec.data(),tag.data()),"reject bad CCM MIC");
 devourer::sta::StationSm station;const uint8_t mac[]={2,1,2,3,4,5};
 check(station.configure(c,"IEEE","password",mac)&&station.has_pmk(),"upstream StationSm uses Mbed TLS");
}
