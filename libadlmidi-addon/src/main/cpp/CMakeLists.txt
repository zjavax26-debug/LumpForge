cmake_minimum_required(VERSION 3.22.1)
project(lumpforge_libadlmidi_jni LANGUAGES C CXX)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

set(ADLMIDI_SOURCE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/libADLMIDI")
if(NOT EXISTS "${ADLMIDI_SOURCE_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "Pinned libADLMIDI source is missing from third_party/libADLMIDI.")
endif()

# Mobile-friendly configuration: embedded MIDI sequencer and banks,
# with the low-CPU DosBox OPL3 emulator only.
set(libADLMIDI_STATIC ON CACHE BOOL "" FORCE)
set(libADLMIDI_SHARED OFF CACHE BOOL "" FORCE)
set(WITH_MIDI_SEQUENCER ON CACHE BOOL "" FORCE)
set(WITH_EMBEDDED_BANKS ON CACHE BOOL "" FORCE)
set(WITH_HQ_RESAMPLER OFF CACHE BOOL "" FORCE)
set(WITH_XMI_SUPPORT OFF CACHE BOOL "" FORCE)
set(WITH_GENADLDATA OFF CACHE BOOL "" FORCE)
set(WITH_GENADLDATA_RUN OFF CACHE BOOL "" FORCE)
set(WITH_MIDIPLAY OFF CACHE BOOL "" FORCE)
set(WITH_ADLMIDI2 OFF CACHE BOOL "" FORCE)
set(WITH_VLC_PLUGIN OFF CACHE BOOL "" FORCE)
set(WITH_OLD_UTILS OFF CACHE BOOL "" FORCE)
set(WITH_UNIT_TESTS OFF CACHE BOOL "" FORCE)
set(BUILD_NO_GREY_BANKS ON CACHE BOOL "" FORCE)
set(ENABLE_FPIC ON CACHE BOOL "" FORCE)

set(USE_DOSBOX_EMULATOR ON CACHE BOOL "" FORCE)
set(USE_NUKED_EMULATOR OFF CACHE BOOL "" FORCE)
set(USE_OPAL_EMULATOR OFF CACHE BOOL "" FORCE)
set(USE_JAVA_EMULATOR OFF CACHE BOOL "" FORCE)
set(USE_ESFMU_EMULATOR OFF CACHE BOOL "" FORCE)
set(USE_MAME_EMULATOR OFF CACHE BOOL "" FORCE)
set(USE_YMFM_EMULATOR OFF CACHE BOOL "" FORCE)
set(USE_NUKED_OPL2_LLE_EMULATOR OFF CACHE BOOL "" FORCE)
set(USE_NUKED_OPL3_LLE_EMULATOR OFF CACHE BOOL "" FORCE)
set(USE_HW_SERIAL OFF CACHE BOOL "" FORCE)

add_subdirectory("${ADLMIDI_SOURCE_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/libadlmidi" EXCLUDE_FROM_ALL)

# The target name intentionally omits the "lib" prefix. Android's CMake
# toolchain adds it when creating libadlmidi_jni.so, loaded by System.loadLibrary.
add_library(adlmidi_jni SHARED native-lib.cpp)
target_compile_features(adlmidi_jni PRIVATE cxx_std_17)
target_include_directories(adlmidi_jni PRIVATE "${ADLMIDI_SOURCE_DIR}/include")
target_compile_options(adlmidi_jni PRIVATE -O2 -ffunction-sections -fdata-sections)

find_library(log-lib log)
find_library(android-lib android)
target_link_libraries(adlmidi_jni PRIVATE ADLMIDI_static ${log-lib} ${android-lib} m)
