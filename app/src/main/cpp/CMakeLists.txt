cmake_minimum_required(VERSION 3.22.1)
project(wifihires_native LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(wifihires_native SHARED
    decoders_impl.c
    progressive_reader.cpp
    audio_decoder.cpp
    uac_driver.cpp
    alsa_direct.cpp
    native_bridge.cpp
)

target_include_directories(wifihires_native PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party
)

target_compile_options(wifihires_native PRIVATE
    -O3
    -Wall
    -Wno-unused-function
    -Wno-unused-variable
)

find_library(log-lib log)

target_link_libraries(wifihires_native
    ${log-lib}
)
