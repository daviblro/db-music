cmake_minimum_required(VERSION 3.22.1)
project(audiodecoders C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Smaller binaries: drop unused functions (the encoders) at link time.
add_compile_options(-O2 -ffunction-sections -fdata-sections -fvisibility=hidden -w)
# 64-bit file offsets on 32-bit ABIs too: DSD files can pass 2 GB.
add_compile_definitions(_FILE_OFFSET_BITS=64)

# ---- WavPack (BSD-3-Clause, third_party/wavpack/COPYING) ----
set(WV third_party/wavpack/src)
add_library(wavpack STATIC
        ${WV}/common_utils.c ${WV}/decorr_utils.c ${WV}/entropy_utils.c
        ${WV}/open_utils.c ${WV}/open_filename.c ${WV}/open_raw.c ${WV}/open_legacy.c
        ${WV}/read_words.c ${WV}/tags.c ${WV}/tag_utils.c
        ${WV}/unpack.c ${WV}/unpack_floats.c ${WV}/unpack_seek.c ${WV}/unpack_utils.c ${WV}/unpack_dsd.c
        ${WV}/extra1.c ${WV}/extra2.c ${WV}/pack.c ${WV}/pack_dns.c ${WV}/pack_floats.c
        ${WV}/pack_utils.c ${WV}/pack_dsd.c ${WV}/write_words.c)
target_include_directories(wavpack PUBLIC third_party/wavpack/include)
target_compile_definitions(wavpack PRIVATE ENABLE_DSD)

# ---- Monkey's Audio (BSD-3-Clause, third_party/mac/License.txt) ----
set(MAC third_party/mac/Source)
file(GLOB MAC_SOURCES ${MAC}/Shared/*.cpp ${MAC}/MACLib/*.cpp ${MAC}/MACLib/Old/*.cpp)
list(FILTER MAC_SOURCES EXCLUDE REGEX "NNFilter(AVX2|AVX512|SSE2|SSE4\\.1|Neon)\\.cpp$")
if(ANDROID_ABI STREQUAL "x86" OR ANDROID_ABI STREQUAL "x86_64")
    list(APPEND MAC_SOURCES ${MAC}/MACLib/NNFilterSSE2.cpp ${MAC}/MACLib/NNFilterSSE4.1.cpp
            ${MAC}/MACLib/NNFilterAVX2.cpp ${MAC}/MACLib/NNFilterAVX512.cpp)
    set_source_files_properties(${MAC}/MACLib/NNFilterSSE2.cpp PROPERTIES COMPILE_FLAGS "-msse2")
    set_source_files_properties(${MAC}/MACLib/NNFilterSSE4.1.cpp PROPERTIES COMPILE_FLAGS "-msse4.1")
    set_source_files_properties(${MAC}/MACLib/NNFilterAVX2.cpp PROPERTIES COMPILE_FLAGS "-mavx2")
    set_source_files_properties(${MAC}/MACLib/NNFilterAVX512.cpp PROPERTIES COMPILE_FLAGS "-mavx512dq -mavx512bw")
else()
    list(APPEND MAC_SOURCES ${MAC}/MACLib/NNFilterNeon.cpp)
endif()
add_library(mac STATIC ${MAC_SOURCES})
target_include_directories(mac PUBLIC ${MAC}/Shared ${MAC}/MACLib)

# ---- JNI bridge and DSD converter (this project) ----
add_library(audiodecoders SHARED decoder_jni.cpp decoder.cpp dsd.cpp)
target_link_libraries(audiodecoders wavpack mac log)
target_link_options(audiodecoders PRIVATE -Wl,--gc-sections -Wl,-z,max-page-size=16384)

# Command-line check run on a device: decodes a file to raw float PCM (see docs/development.md).
option(BUILD_DECODER_TEST "Build the decoder_test executable" OFF)
if(BUILD_DECODER_TEST)
    add_executable(decoder_test decoder_test.cpp decoder.cpp dsd.cpp)
    target_link_libraries(decoder_test wavpack mac)
endif()
