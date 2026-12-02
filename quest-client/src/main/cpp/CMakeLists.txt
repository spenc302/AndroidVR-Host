cmake_minimum_required(VERSION 3.22.1)
project(androidvr_openxr LANGUAGES CXX)

find_package(OpenXR REQUIRED CONFIG)

add_library(androidvr_openxr SHARED
    openxr_probe.cpp
    openxr_session.cpp
)
target_compile_features(androidvr_openxr PRIVATE cxx_std_17)
target_compile_options(androidvr_openxr PRIVATE -Wall -Wextra)
target_link_libraries(androidvr_openxr PRIVATE
    OpenXR::openxr_loader
    EGL
    GLESv2
    android
    log
)
