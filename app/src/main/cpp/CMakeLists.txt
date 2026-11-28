# Based on BenjyRead/JNI-Stockfish (GPL-3.0) — builds Stockfish 17.1 as a JNI library.
cmake_minimum_required(VERSION 3.18.1)
project("stockfishjni")

file(GLOB SF_SOURCES
        ${CMAKE_CURRENT_SOURCE_DIR}/stockfish/*.cpp
        ${CMAKE_CURRENT_SOURCE_DIR}/stockfish/syzygy/*.cpp
        ${CMAKE_CURRENT_SOURCE_DIR}/stockfish/nnue/*.cpp
        ${CMAKE_CURRENT_SOURCE_DIR}/stockfish/nnue/features/*.cpp)
# main.cpp is replaced by the JNI bridge entry point.
list(REMOVE_ITEM SF_SOURCES ${CMAKE_CURRENT_SOURCE_DIR}/stockfish/main.cpp)

add_library(stockfishjni SHARED bridge.cpp ${SF_SOURCES})

target_include_directories(stockfishjni PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}
        ${CMAKE_CURRENT_SOURCE_DIR}/stockfish)

# Networks are shipped as assets and loaded at runtime (no incbin embedding).
target_compile_definitions(stockfishjni PRIVATE NNUE_EMBEDDING_OFF USE_PTHREADS NDEBUG)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    target_compile_definitions(stockfishjni PRIVATE IS_64BIT USE_POPCNT USE_NEON=8)
elseif(ANDROID_ABI STREQUAL "x86_64")
    target_compile_definitions(stockfishjni PRIVATE IS_64BIT USE_POPCNT USE_SSE2 USE_SSSE3 USE_SSE41)
    target_compile_options(stockfishjni PRIVATE -msse4.1 -mssse3 -mpopcnt)
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_definitions(stockfishjni PRIVATE USE_NEON=7)
    target_compile_options(stockfishjni PRIVATE -mfpu=neon)
endif()

target_compile_options(stockfishjni PRIVATE -O3 -fno-strict-aliasing -flto=thin)
target_link_options(stockfishjni PRIVATE -flto=thin)
find_library(log-lib log)
target_link_libraries(stockfishjni ${log-lib})
