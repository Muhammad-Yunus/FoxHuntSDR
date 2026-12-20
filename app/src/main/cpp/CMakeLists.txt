cmake_minimum_required(VERSION 3.22.1)
project("rtlsdr_jni")

# Drop-in native bridge build script for RTL-SDR V3 USB-OTG integration.
# To enable direct USB bulk streaming in an NDK build environment:
# 1. Place prebuilt libusb-1.0.so and librtlsdr.so under src/main/jniLibs/${ANDROID_ABI}/
# 2. Place rtl-sdr.h under src/main/cpp/include/
# 3. Enable externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } } in app/build.gradle.kts

add_library(
    rtlsdr_jni
    SHARED
    rtlsdr_jni.cpp
)

find_library(log-lib log)

target_link_libraries(
    rtlsdr_jni
    ${log-lib}
)
