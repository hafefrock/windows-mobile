cmake_minimum_required(VERSION 3.22.1)
project(winmobile_pty C)

add_library(winmobile_pty SHARED src/pty.c)

target_compile_options(winmobile_pty PRIVATE -Wall -Wextra -Werror=implicit-function-declaration)
target_link_libraries(winmobile_pty log)
# Selaras halaman 16 KB (Android 15+), sama seperti libproot.
target_link_options(winmobile_pty PRIVATE -Wl,-z,max-page-size=16384)
