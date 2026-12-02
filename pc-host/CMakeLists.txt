cmake_minimum_required(VERSION 3.22)
project(androidvr_pc_transport LANGUAGES CXX)

option(ANDROIDVR_BUILD_TESTS "Build PC protocol/parser unit tests" OFF)

option(ANDROIDVR_ENABLE_MEDIA_FOUNDATION "Build the Windows Media Foundation encoder" ON)
option(ANDROIDVR_ENABLE_OPENVR "Build SteamVR virtual driver and optional mirror capture modules" OFF)
set(ANDROIDVR_OPENVR_SDK_ROOT "" CACHE PATH "Root of the Valve OpenVR SDK")
option(ANDROIDVR_ENABLE_OCULUS_PC "Build the optional Oculus PC mirror capture module" OFF)
set(ANDROIDVR_OCULUS_SDK_ROOT "" CACHE PATH "Root of the Oculus PC SDK")

add_library(androidvr_avrm STATIC
    src/AvrmClient.cpp
)
target_include_directories(androidvr_avrm PUBLIC include)
target_compile_features(androidvr_avrm PUBLIC cxx_std_17)

add_library(androidvr_tracking STATIC
    src/TrackingSample.cpp
)
target_include_directories(androidvr_tracking PUBLIC include)
target_compile_features(androidvr_tracking PUBLIC cxx_std_17)

if(WIN32)
    target_link_libraries(androidvr_avrm PUBLIC ws2_32)
    target_compile_definitions(androidvr_avrm PRIVATE WIN32_LEAN_AND_MEAN NOMINMAX)
endif()

add_executable(androidvr_pc_bridge src/main.cpp)
target_link_libraries(androidvr_pc_bridge PRIVATE androidvr_avrm)

if(WIN32 AND ANDROIDVR_ENABLE_MEDIA_FOUNDATION)
    add_library(androidvr_media_foundation STATIC
        src/MediaFoundationH264Encoder.cpp
    )
    target_include_directories(androidvr_media_foundation PUBLIC include)
    target_compile_features(androidvr_media_foundation PUBLIC cxx_std_17)
    target_compile_definitions(androidvr_media_foundation PRIVATE WIN32_LEAN_AND_MEAN NOMINMAX)
    target_link_libraries(androidvr_media_foundation
        PUBLIC mfplat mfreadwrite mfuuid ole32 oleaut32 wmcodecdspuuid)
endif()

if(ANDROIDVR_ENABLE_OPENVR)
    if(NOT WIN32 OR NOT ANDROIDVR_ENABLE_MEDIA_FOUNDATION)
        message(FATAL_ERROR "The OpenVR D3D11 capture adapter requires native Windows and Media Foundation.")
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


    add_library(androidvr_openvr_driver SHARED
        openvr-driver/AndroidVRDriver.cpp
    )
    target_include_directories(androidvr_openvr_driver PRIVATE
        include "${ANDROIDVR_OPENVR_INCLUDE_DIR}")
    target_compile_features(androidvr_openvr_driver PRIVATE cxx_std_17)
    target_compile_definitions(androidvr_openvr_driver PRIVATE WIN32_LEAN_AND_MEAN NOMINMAX)
    target_link_libraries(androidvr_openvr_driver PRIVATE
        androidvr_avrm androidvr_tracking androidvr_media_foundation "${ANDROIDVR_OPENVR_LIBRARY}" d3d11 dxgi)
    set(_androidvr_driver_output "${CMAKE_BINARY_DIR}/steamvr-driver/androidvr/bin/win64")
    set_target_properties(androidvr_openvr_driver PROPERTIES
        PREFIX ""
        OUTPUT_NAME "driver_androidvr"
        RUNTIME_OUTPUT_DIRECTORY "${_androidvr_driver_output}"
        RUNTIME_OUTPUT_DIRECTORY_RELEASE "${_androidvr_driver_output}"
        RUNTIME_OUTPUT_DIRECTORY_DEBUG "${_androidvr_driver_output}"
        RUNTIME_OUTPUT_DIRECTORY_RELWITHDEBINFO "${_androidvr_driver_output}"
        RUNTIME_OUTPUT_DIRECTORY_MINSIZEREL "${_androidvr_driver_output}"
    )
    add_custom_command(TARGET androidvr_openvr_driver POST_BUILD
        COMMAND ${CMAKE_COMMAND} -E copy_if_different
            "${CMAKE_CURRENT_SOURCE_DIR}/openvr-driver/driver.vrdrivermanifest"
            "${CMAKE_BINARY_DIR}/steamvr-driver/androidvr/driver.vrdrivermanifest"
        COMMAND ${CMAKE_COMMAND} -E copy_directory
            "${CMAKE_CURRENT_SOURCE_DIR}/openvr-driver/resources"
            "${CMAKE_BINARY_DIR}/steamvr-driver/androidvr/resources"
    )

    add_executable(androidvr_openvr_host src/openvr_main.cpp)
    target_compile_features(androidvr_openvr_host PRIVATE cxx_std_17)
    target_compile_definitions(androidvr_openvr_host PRIVATE WIN32_LEAN_AND_MEAN NOMINMAX)
    target_link_libraries(androidvr_openvr_host PRIVATE
        androidvr_avrm androidvr_media_foundation androidvr_openvr_capture)
endif()

if(ANDROIDVR_ENABLE_OCULUS_PC)
    if(NOT WIN32)
        message(FATAL_ERROR "The Oculus PC mirror capture adapter is Windows-only.")
    endif()
    find_path(ANDROIDVR_OCULUS_INCLUDE_DIR OVR_CAPI.h
        HINTS
            "${ANDROIDVR_OCULUS_SDK_ROOT}/LibOVR/Include"
            "${ANDROIDVR_OCULUS_SDK_ROOT}/Include"
        REQUIRED
    )
    find_library(ANDROIDVR_OCULUS_LIBRARY LibOVR
        HINTS
            "${ANDROIDVR_OCULUS_SDK_ROOT}/LibOVR/Lib/Windows/x64/Release"
            "${ANDROIDVR_OCULUS_SDK_ROOT}/Lib/Windows/x64/Release"
        REQUIRED
    )
    add_library(androidvr_oculus_capture STATIC
        src/OculusPcMirrorCapture.cpp
    )
    target_include_directories(androidvr_oculus_capture
        PUBLIC include "${ANDROIDVR_OCULUS_INCLUDE_DIR}")
    target_compile_features(androidvr_oculus_capture PUBLIC cxx_std_17)
    target_compile_definitions(androidvr_oculus_capture PRIVATE WIN32_LEAN_AND_MEAN NOMINMAX)
    target_link_libraries(androidvr_oculus_capture
        PUBLIC "${ANDROIDVR_OCULUS_LIBRARY}" d3d11 dxgi)
endif()

if(ANDROIDVR_BUILD_TESTS)
    enable_testing()
    add_executable(androidvr_tracking_tests tests/TrackingSampleTests.cpp)
    target_compile_features(androidvr_tracking_tests PRIVATE cxx_std_17)
    target_link_libraries(androidvr_tracking_tests PRIVATE androidvr_tracking)
    add_test(NAME androidvr_tracking_tests COMMAND androidvr_tracking_tests)
endif()
