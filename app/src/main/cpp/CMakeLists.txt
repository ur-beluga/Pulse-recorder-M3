cmake_minimum_required(VERSION 3.22.1)
project(pulse_tinyasr C)

set(TINYASR_DIR "${CMAKE_CURRENT_SOURCE_DIR}/tinyasr")
set(TINYASR_LIB "${TINYASR_DIR}/libs/${ANDROID_ABI}/libtinyasr.a")

add_library(pulse_tinyasr SHARED tinyasr_jni.c)

target_include_directories(pulse_tinyasr PRIVATE "${TINYASR_DIR}/include")
target_compile_options(pulse_tinyasr PRIVATE -O3 -Wall -Wextra)
target_link_options(pulse_tinyasr PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections")

find_library(log-lib log)

if(EXISTS "${TINYASR_LIB}")
    add_library(tinyasr_prebuilt STATIC IMPORTED)
    set_target_properties(tinyasr_prebuilt PROPERTIES IMPORTED_LOCATION "${TINYASR_LIB}")
    target_compile_definitions(pulse_tinyasr PRIVATE PULSE_HAS_TINYASR=1)
    target_link_libraries(pulse_tinyasr tinyasr_prebuilt ${log-lib} m dl)
else()
    message(WARNING "TinyASR static library not found at ${TINYASR_LIB}; building stub JNI wrapper.")
    target_link_libraries(pulse_tinyasr ${log-lib})
endif()
