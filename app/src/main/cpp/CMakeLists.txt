cmake_minimum_required(VERSION 3.18.1)
project(nexiqbridge C)
add_library(nexiqbridge SHARED nexiq_bridge.c)
find_library(log-lib log)
target_link_libraries(nexiqbridge ${log-lib} dl)
# Android 15+ devices may use 16 KB memory pages; align our library for them.
target_link_options(nexiqbridge PRIVATE "-Wl,-z,max-page-size=16384")
