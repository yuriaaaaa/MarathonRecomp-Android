# Host (x86_64 Linux) build of Marathon Recompiled's code-generation tools only:
# XenonRecomp, XenosRecomp, u8extract, xexshaderextract and file_to_c. android/build.sh runs them before the
# NDK build, because the Android build of MarathonRecompLib uses their pre-generated output.
cmake_minimum_required(VERSION 3.20)
project(MarathonHostTools C CXX)

get_filename_component(R "${CMAKE_CURRENT_SOURCE_DIR}/../.." ABSOLUTE)
set(MARATHON_RECOMP_THIRDPARTY_ROOT "${R}/thirdparty")
set(MARATHON_RECOMP_TOOLS_ROOT "${R}/tools")
set(CMAKE_CXX_STANDARD 20)
set(BUILD_SHARED_LIBS OFF)
add_subdirectory("${R}/tools" tools)

set(LIB "${R}/MarathonRecompLib")
target_compile_definitions(XenosRecomp PRIVATE MARATHON_RECOMP)

# The XenonRecomp configuration, with paths relative to the folder it is written to.
set(MARATHON_ANDROID_GENERATED "${CMAKE_CURRENT_BINARY_DIR}/generated" CACHE PATH "Output folder for the generated game code")
file(MAKE_DIRECTORY "${MARATHON_ANDROID_GENERATED}/ppc" "${MARATHON_ANDROID_GENERATED}/shader")
file(RELATIVE_PATH XENON_RECOMP_IN_SWITCH_TABLE_REL "${CMAKE_CURRENT_BINARY_DIR}" "${LIB}/config/switch_table.toml")
file(RELATIVE_PATH XENON_RECOMP_IN_XEX_REL "${CMAKE_CURRENT_BINARY_DIR}" "${LIB}/private/default.xex")
file(RELATIVE_PATH XENON_RECOMP_OUT_DIR_REL "${CMAKE_CURRENT_BINARY_DIR}" "${MARATHON_ANDROID_GENERATED}/ppc")
configure_file("${LIB}/config/Marathon.toml.in" "${CMAKE_CURRENT_BINARY_DIR}/Marathon.toml")

# Optional reverse-engineering helper (not needed for the build): prints default.xex's sections
# and dumps the mapped image, which android/tools/classify_patches.py reads.
add_executable(xexinfo EXCLUDE_FROM_ALL xexinfo/xexinfo.cpp)
target_link_libraries(xexinfo PRIVATE XenonUtils)
