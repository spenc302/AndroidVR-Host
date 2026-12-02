cmake_minimum_required(VERSION 3.22)
project(androidvr_pc_transport LANGUAGES CXX)

add_library(androidvr_avrm STATIC
    src/AvrmClient.cpp
)
target_include_directories(androidvr_avrm PUBLIC include)
target_compile_features(androidvr_avrm PUBLIC cxx_std_17)

if(WIN32)
    target_link_libraries(androidvr_avrm PUBLIC ws2_32)
endif()
