// SPDX-License-Identifier: GPL-2.0-only
#pragma once
#include <array>
#include <cstdint>
#include <cstring>
#include <limits>
#include <mbedtls/ccm.h>
#include <mbedtls/md.h>
#include <mbedtls/nist_kw.h>
#include <mbedtls/pkcs5.h>
#include <mbedtls/platform_util.h>
#include "sta/CryptoOps.h"
namespace wifi_euy {
template<size_t N> struct Secret {
 std::array<uint8_t,N> bytes{};
 Secret()=default;Secret(const Secret&)=delete;Secret& operator=(const Secret&)=delete;
 ~Secret(){mbedtls_platform_zeroize(bytes.data(),bytes.size());}
};
// Only call standard library primitives; the WPA2 state machine is upstream.
struct StationCrypto final : devourer::sta::CryptoOps {
 bool aes_ccm(bool encrypt,const uint8_t key[16],const uint8_t nonce[13],
              const uint8_t* aad,size_t al,const uint8_t* in,size_t il,uint8_t* out,uint8_t* tag) override {
  mbedtls_ccm_context c;mbedtls_ccm_init(&c);
  int rc=mbedtls_ccm_setkey(&c,MBEDTLS_CIPHER_ID_AES,key,128);
  if(rc==0){
   rc=encrypt?mbedtls_ccm_encrypt_and_tag(&c,il,nonce,13,aad,al,in,out,tag,8)
             :mbedtls_ccm_auth_decrypt(&c,il,nonce,13,aad,al,in,out,tag,8);
  }
  mbedtls_ccm_free(&c);if(rc!=0&&out&&il)mbedtls_platform_zeroize(out,il);
  return rc==0;
 }
 bool hmac_sha1(const uint8_t* key,size_t kl,const uint8_t* in,size_t il,uint8_t out[20]) override {
  auto* md=mbedtls_md_info_from_type(MBEDTLS_MD_SHA1);
  return md&&mbedtls_md_hmac(md,key,kl,in,il,out)==0;
 }
 bool pbkdf2_sha1(const char* pass,const uint8_t* salt,size_t sl,unsigned rounds,uint8_t* out,size_t ol) override {
  if(!pass||!rounds||ol>UINT32_MAX)return false;
  return mbedtls_pkcs5_pbkdf2_hmac_ext(MBEDTLS_MD_SHA1,reinterpret_cast<const uint8_t*>(pass),
       std::strlen(pass),salt,sl,rounds,static_cast<uint32_t>(ol),out)==0;
 }
 bool aes_key_unwrap(const uint8_t* kek,size_t kl,const uint8_t* in,size_t il,uint8_t* out) override {
  if((kl!=16&&kl!=32)||il<24||il%8!=0)return false;
  mbedtls_nist_kw_context c;mbedtls_nist_kw_init(&c);
  size_t ol=0;int rc=mbedtls_nist_kw_setkey(&c,MBEDTLS_CIPHER_ID_AES,kek,static_cast<unsigned>(kl*8),0);
  if(rc==0)rc=mbedtls_nist_kw_unwrap(&c,MBEDTLS_KW_MODE_KW,in,il,out,&ol,il-8);
  mbedtls_nist_kw_free(&c);
  if(rc!=0||ol!=il-8){mbedtls_platform_zeroize(out,il-8);return false;}
  return true;
 }
};
}
