cmake_policy(SET CMP0077 NEW)

if (ANDROID)
    # Android port: no vcpkg. FreeType is prebuilt for arm64 (see android/README).
    set(MSDF_ATLAS_USE_VCPKG OFF CACHE BOOL "" FORCE)
endif()

set(MSDF_ATLAS_BUILD_STANDALONE OFF)
set(MSDF_ATLAS_USE_SKIA OFF)
set(MSDF_ATLAS_NO_ARTERY_FONT ON)
set(MSDFGEN_DISABLE_PNG ON)

set(SDLMIXER_DEPS_SHARED OFF)
set(SDLMIXER_VENDORED ON)
set(SDLMIXER_FLAC OFF)
set(SDLMIXER_MOD OFF)
set(SDLMIXER_MP3 OFF)
set(SDLMIXER_MIDI OFF)
set(SDLMIXER_OPUS OFF)
set(SDLMIXER_VORBIS_STB OFF)
set(SDLMIXER_WAVPACK OFF)

set(ZLIB_BUILD_TESTING OFF)
set(ZLIB_BUILD_SHARED OFF)
set(ZLIB_INSTALL OFF)

if (CMAKE_SYSTEM_NAME MATCHES "Linux")
    set(PLUME_SDL3_VULKAN_ENABLED ON CACHE BOOL "")
endif()

if (WIN32)
    set(PLUME_D3D12_AGILITY_SDK_ENABLED ON CACHE BOOL "")
endif()

if (APPLE AND CMAKE_OSX_ARCHITECTURES)
    set(BASE_ARCHITECTURE "${CMAKE_OSX_ARCHITECTURES}")
elseif (CMAKE_SYSTEM_PROCESSOR)
    set(BASE_ARCHITECTURE "${CMAKE_SYSTEM_PROCESSOR}")
else()
    set(BASE_ARCHITECTURE "${CMAKE_HOST_SYSTEM_PROCESSOR}")
endif()

# Next, match common architecture strings down to a known common value.
if (BASE_ARCHITECTURE MATCHES "(x86)|(X86)|(amd64)|(AMD64)")
    set(ARCHITECTURE "x86_64")
elseif (BASE_ARCHITECTURE MATCHES "(aarch64)|(AARCH64)|(arm64)|(ARM64)")
    set(ARCHITECTURE "arm64")
else()
    message(FATAL_ERROR "Unsupported CPU architecture: ${BASE_ARCHITECTURE}")
endif()

add_subdirectory("${MARATHON_RECOMP_THIRDPARTY_ROOT}/msdf-atlas-gen")
if (ANDROID)
    # Android port: the installer's file picker lists <root>/import instead.
    add_library(nfd STATIC "${CMAKE_SOURCE_DIR}/MarathonRecomp/os/android/nfd_android.cpp")
    target_include_directories(nfd PUBLIC "${MARATHON_RECOMP_THIRDPARTY_ROOT}/nativefiledialog-extended/src/include")
    target_include_directories(nfd PRIVATE "${CMAKE_SOURCE_DIR}/MarathonRecomp")
    add_library(nfd::nfd ALIAS nfd)
else()
    add_subdirectory("${MARATHON_RECOMP_THIRDPARTY_ROOT}/nativefiledialog-extended")
endif()
add_subdirectory("${MARATHON_RECOMP_THIRDPARTY_ROOT}/o1heap")
add_subdirectory("${MARATHON_RECOMP_THIRDPARTY_ROOT}/SDL")
add_subdirectory("${MARATHON_RECOMP_THIRDPARTY_ROOT}/SDL_mixer")
add_subdirectory("${MARATHON_RECOMP_THIRDPARTY_ROOT}/plume")
if (ANDROID)
    # Android port: the same FFmpeg version and xmaframes patch as ffmpeg-core, built with the NDK
    # with only the decoders the game uses (see android/build.sh).
    add_library(ffmpeg INTERFACE)
    target_include_directories(ffmpeg INTERFACE "${MARATHON_ANDROID_FFMPEG}/include")
    target_link_libraries(ffmpeg INTERFACE
        "${MARATHON_ANDROID_FFMPEG}/lib/libavformat.a"
        "${MARATHON_ANDROID_FFMPEG}/lib/libavcodec.a"
        "${MARATHON_ANDROID_FFMPEG}/lib/libswscale.a"
        "${MARATHON_ANDROID_FFMPEG}/lib/libswresample.a"
        "${MARATHON_ANDROID_FFMPEG}/lib/libavutil.a")
else()
    add_subdirectory("${MARATHON_RECOMP_THIRDPARTY_ROOT}/ffmpeg-core")
endif()
add_subdirectory("${MARATHON_RECOMP_THIRDPARTY_ROOT}/zlib")
