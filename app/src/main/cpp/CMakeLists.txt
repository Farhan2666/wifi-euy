cmake_minimum_required(VERSION 3.22)
project(wifi_euy_radio LANGUAGES C CXX)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(DEPS "${CMAKE_CURRENT_SOURCE_DIR}/../../../../.radio-deps")
set(USB "${DEPS}/libusb")
set(DVR "${DEPS}/devourer")
if(NOT ANDROID)
  message(FATAL_ERROR "Radio lab requires Android NDK")
endif()
if(NOT EXISTS "${USB}/libusb/libusb.h" OR NOT EXISTS "${DVR}/CMakeLists.txt")
  message(FATAL_ERROR "Run bash scripts/fetch-radio-deps.sh before enabling radio lab")
endif()
# libusb v1.0.29's Android makefile defines these exact translation units.
add_library(wifi_libusb STATIC
  "${USB}/libusb/core.c" "${USB}/libusb/descriptor.c"
  "${USB}/libusb/hotplug.c" "${USB}/libusb/io.c"
  "${USB}/libusb/sync.c" "${USB}/libusb/strerror.c"
  "${USB}/libusb/os/linux_usbfs.c" "${USB}/libusb/os/events_posix.c"
  "${USB}/libusb/os/threads_posix.c" "${USB}/libusb/os/linux_netlink.c")
target_include_directories(wifi_libusb PUBLIC "${USB}/libusb"
  PRIVATE "${USB}/android" "${USB}/libusb/os")
target_compile_options(wifi_libusb PRIVATE -fvisibility=hidden -pthread)
target_link_libraries(wifi_libusb PUBLIC log)
# Devourer's CMake uses pkg-config to locate libusb. Supply Android headers
# only via the .pc; attach the locally built static library as a CMake target.
# Never link against a host Linux libusb.
file(MAKE_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/pc")
file(WRITE "${CMAKE_CURRENT_BINARY_DIR}/pc/libusb-1.0.pc"
"Name: libusb-1.0\nDescription: Android source target\nVersion: 1.0.29\nCflags: -I${USB}/libusb\nLibs:\n")
set(ENV{PKG_CONFIG_PATH} "${CMAKE_CURRENT_BINARY_DIR}/pc")
set(ENV{PKG_CONFIG_LIBDIR} "${CMAKE_CURRENT_BINARY_DIR}/pc")
set(PKG_CONFIG_USE_CMAKE_PREFIX_PATH FALSE)
set(CMAKE_DISABLE_FIND_PACKAGE_OpenSSL TRUE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(DEVOURER_JAGUAR1 OFF CACHE BOOL "" FORCE)
set(DEVOURER_JAGUAR2_8822B ON CACHE BOOL "" FORCE)
foreach(opt DEVOURER_8814 DEVOURER_JAGUAR2_8821C DEVOURER_JAGUAR3_8822C
 DEVOURER_JAGUAR3_8822E DEVOURER_8733B DEVOURER_KESTREL_8852B
 DEVOURER_KESTREL_8852C DEVOURER_PCIE DEVOURER_MT7612U DEVOURER_MT76X0U)
 set(${opt} OFF CACHE BOOL "" FORCE)
endforeach()
set(DEVOURER_LOG_MAX_LEVEL WARN CACHE STRING "" FORCE)
add_subdirectory("${DVR}" "${CMAKE_CURRENT_BINARY_DIR}/devourer" EXCLUDE_FROM_ALL)
target_link_libraries(devourer PUBLIC wifi_libusb)
# Mbed TLS supplies audited crypto primitives; Devourer owns the WPA2 protocol.
set(ENABLE_PROGRAMS OFF CACHE BOOL "" FORCE)
set(ENABLE_TESTING OFF CACHE BOOL "" FORCE)
set(MBEDTLS_FATAL_WARNINGS OFF CACHE BOOL "" FORCE)
set(USE_SHARED_MBEDTLS_LIBRARY OFF CACHE BOOL "" FORCE)
set(USE_STATIC_MBEDTLS_LIBRARY ON CACHE BOOL "" FORCE)
if(NOT EXISTS "${DEPS}/mbedtls/framework/CMakeLists.txt")
  message(FATAL_ERROR "Run scripts/fetch-radio-deps.sh for pinned Mbed TLS and framework")
endif()
add_subdirectory("${DEPS}/mbedtls" "${CMAKE_CURRENT_BINARY_DIR}/mbedtls" EXCLUDE_FROM_ALL)
add_library(wifi_radio SHARED radio_jni.cpp station_lab.cpp mt7601_usb_link.cpp)
target_link_libraries(wifi_radio PRIVATE devourer wifi_libusb mbedcrypto log)
