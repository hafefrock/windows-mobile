# Milik Windows Mobile. Setara shizuku-embedded/Shizuku/manager/src/main/jni/CMakeLists.txt,
# tetapi memakai CMake 3.22 (yang terpasang di CI) dan merujuk sumber upstream apa adanya.
cmake_minimum_required(VERSION 3.22)

project("shizuku-adb")

set(CMAKE_CXX_STANDARD 17)

get_filename_component(UPSTREAM_JNI
        "${CMAKE_CURRENT_LIST_DIR}/../../../../Shizuku/manager/src/main/jni" ABSOLUTE)
include_directories(${UPSTREAM_JNI})

add_compile_options(-Werror=format -fdata-sections -ffunction-sections -fno-exceptions -fno-rtti -fno-threadsafe-statics)

if (NOT CMAKE_BUILD_TYPE STREQUAL "Debug")
    message("Building Release...")

    add_compile_options(-Os -flto -fvisibility=hidden -fvisibility-inlines-hidden)
    add_link_options(-flto -Wl,--exclude-libs,ALL -Wl,--gc-sections -Wl,--strip-all)
else ()
    message("Building Debug...")

    add_definitions(-DDEBUG)
endif ()

find_package(boringssl REQUIRED CONFIG)
find_package(cxx REQUIRED CONFIG)

# Starter server Shizuku: berupa executable yang dipaketkan sebagai libshizuku.so
add_executable(libshizuku.so
        ${UPSTREAM_JNI}/starter.cpp
        ${UPSTREAM_JNI}/misc.cpp
        ${UPSTREAM_JNI}/selinux.cpp
        ${UPSTREAM_JNI}/cgroup.cpp)

target_link_libraries(libshizuku.so log cxx::cxx)

if (NOT CMAKE_BUILD_TYPE STREQUAL "Debug")
    add_custom_command(TARGET libshizuku.so POST_BUILD
            COMMAND ${CMAKE_STRIP} --remove-section=.comment "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}/libshizuku.so")
endif ()

# Pairing Wireless Debugging (SPAKE2 + AES-GCM lewat boringssl), dimuat lewat System.loadLibrary("adb")
add_library(adb SHARED
        ${UPSTREAM_JNI}/adb_pairing.cpp
        ${UPSTREAM_JNI}/misc.cpp)

target_link_libraries(adb log boringssl::crypto_static cxx::cxx)

if (NOT CMAKE_BUILD_TYPE STREQUAL "Debug")
    add_custom_command(TARGET adb POST_BUILD
            COMMAND ${CMAKE_STRIP} --remove-section=.comment "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}/libadb.so")
endif ()
