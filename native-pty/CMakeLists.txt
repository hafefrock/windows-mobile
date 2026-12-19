cmake_minimum_required(VERSION 3.22.1)
project(winmobile_pty C)

add_library(winmobile_pty SHARED src/pty_stub.c)
