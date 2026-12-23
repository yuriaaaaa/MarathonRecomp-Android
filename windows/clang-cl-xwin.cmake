# Cross toolchain: clang-cl 19 for x64 Windows on Linux, with an xwin sysroot (env XWIN).
set(CMAKE_SYSTEM_NAME Windows)
set(CMAKE_SYSTEM_VERSION 10.0)
set(CMAKE_SYSTEM_PROCESSOR AMD64)
set(XWIN "$ENV{XWIN}")
if(NOT EXISTS "${XWIN}/crt/include")
    message(FATAL_ERROR "Set the XWIN environment variable to an xwin splat folder (see windows/README.md)")
endif()

set(CMAKE_C_COMPILER clang-cl-19)
set(CMAKE_CXX_COMPILER clang-cl-19)
set(CMAKE_LINKER lld-link-19)
set(CMAKE_AR llvm-lib-19)
set(CMAKE_RC_COMPILER llvm-rc-19)
set(CMAKE_MT llvm-mt-19)
set(CMAKE_C_COMPILER_TARGET x86_64-pc-windows-msvc)
set(CMAKE_CXX_COMPILER_TARGET x86_64-pc-windows-msvc)

set(_flags "")
set(_rc "")
foreach(_dir crt/include sdk/include/ucrt sdk/include/um sdk/include/shared sdk/include/winrt sdk/include/cppwinrt)
    string(APPEND _flags " /imsvc${XWIN}/${_dir}")
    string(APPEND _rc " /I${XWIN}/${_dir}")
endforeach()
# Libraries built by vcpkg need the same static C runtime as the game.
if(VCPKG_CRT_LINKAGE STREQUAL "static")
    set(CMAKE_MSVC_RUNTIME_LIBRARY MultiThreaded CACHE STRING "")
    string(APPEND _flags " /MT")
endif()
# VCPKG_* is empty outside vcpkg.
set(CMAKE_C_FLAGS_INIT "${_flags} /EHsc ${VCPKG_C_FLAGS}")
set(CMAKE_CXX_FLAGS_INIT "${_flags} /EHsc ${VCPKG_CXX_FLAGS}")
set(CMAKE_RC_FLAGS_INIT "${_rc}")

set(_lib "/libpath:${XWIN}/crt/lib/x86_64 /libpath:${XWIN}/sdk/lib/um/x86_64 /libpath:${XWIN}/sdk/lib/ucrt/x86_64")
set(CMAKE_EXE_LINKER_FLAGS_INIT "${_lib}")
set(CMAKE_SHARED_LINKER_FLAGS_INIT "${_lib}")
set(CMAKE_MODULE_LINKER_FLAGS_INIT "${_lib}")

# xwin has no debug C runtime.
set(CMAKE_TRY_COMPILE_CONFIGURATION Release)
set(CMAKE_FIND_ROOT_PATH_MODE_PROGRAM NEVER)
# find_library() does not look at the linker flags above.
list(APPEND CMAKE_LIBRARY_PATH "${XWIN}/sdk/lib/um/x86_64")
