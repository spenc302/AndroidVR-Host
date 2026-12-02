cmake_minimum_required(VERSION 3.22)
project(androidvr_pc_transport LANGUAGES CXX)

option(ANDROIDVR_ENABLE_OPENVR "Build the optional SteamVR mirror capture module" OFF)
set(ANDROIDVR_OPENVR_SDK_ROOT "" CACHE PATH "Root of the Valve OpenVR SDK")

add_library(androidvr_avrm STATIC
    src/AvrmClient.cpp
)
target_include_directories(androidvr_avrm PUBLIC include)
target_compile_features(androidvr_avrm PUBLIC cxx_std_17)

if(WIN32)
    target_link_libraries(androidvr_avrm PUBLIC ws2_32)
    target_compile_definitions(androidvr_avrm PRIVATE WIN32_LEAN_AND_MEAN NOMINMAX)
endif()

add_executable(androidvr_pc_bridge src/main.cpp)
target_link_libraries(androidvr_pc_bridge PRIVATE androidvr_avrm)

if(WIN32)
    add_library(androidvr_media_foundation STATIC
        src/MediaFoundationH264Encoder.cpp
    )
    target_include_directories(androidvr_media_foundation PUBLIC include)
    target_compile_features(androidvr_media_foundation PUBLIC cxx_std_17)
    target_compile_definitions(androidvr_media_foundation PRIVATE WIN32_LEAN_AND_MEAN NOMINMAX)
    target_link_libraries(androidvr_media_foundation
        PUBLIC mfplat mfreadwrite mfuuid ole32 wmcodecdspuuid)
endif()

if(ANDROIDVR_ENABLE_OPENVR)
    if(NOT WIN32)
        message(FATAL_ERROR "The OpenVR D3D11 capture adapter is Windows-only.")
    endif()
    find_path(ANDROIDVR_OPENVR_INCLUDE_DIR openvr.h
        HINTS
            "${ANDROIDVR_OPENVR_SDK_ROOT}/headers"
            "${ANDROIDVR_OPENVR_SDK_ROOT}/include"
        REQUIRED
    )
    find_library(ANDROIDVR_OPENVR_LIBRARY openvr_api
        HINTS
            "${ANDROIDVR_OPENVR_SDK_ROOT}/lib/win64"
            "${ANDROIDVR_OPENVR_SDK_ROOT}/bin/win64"
            "${ANDROIDVR_OPENVR_SDK_ROOT}/lib"
        REQUIRED
    )
    add_library(androidvr_openvr_capture STATIC
        src/OpenVrD3D11Capture.cpp
    )
    target_include_directories(androidvr_openvr_capture
        PUBLIC include "${ANDROIDVR_OPENVR_INCLUDE_DIR}")
    target_compile_features(androidvr_openvr_capture PUBLIC cxx_std_17)
    target_compile_definitions(androidvr_openvr_capture PRIVATE WIN32_LEAN_AND_MEAN NOMINMAX)
    target_link_libraries(androidvr_openvr_capture
        PUBLIC androidvr_avrm androidvr_media_foundation "${ANDROIDVR_OPENVR_LIBRARY}" d3d11 dxgi)

    add_executable(androidvr_openvr_host src/openvr_main.cpp)
    target_compile_features(androidvr_openvr_host PRIVATE cxx_std_17)
    target_compile_definitions(androidvr_openvr_host PRIVATE WIN32_LEAN_AND_MEAN NOMINMAX)
    target_link_libraries(androidvr_openvr_host PRIVATE
        androidvr_avrm androidvr_media_foundation androidvr_openvr_capture)
endif()
