cmake_minimum_required(VERSION 3.22.1)
project(voxel_android_bridge LANGUAGES C CXX)

add_library(tessera_bridge SHARED
    voxel_android_bridge.cpp
    android_embedded_jvm.cpp
    android_game_surface_bridge.cpp
)

target_compile_features(tessera_bridge PRIVATE cxx_std_17)
target_compile_options(tessera_bridge PRIVATE -Wall -Wextra -Werror=return-type)
target_link_options(tessera_bridge PRIVATE -Wl,-z,max-page-size=16384)
target_link_libraries(tessera_bridge
    android
    log
    vulkan
    dl
)

add_library(main SHARED
    sdl_main.cpp
)

target_compile_features(main PRIVATE cxx_std_17)
target_compile_options(main PRIVATE -Wall -Wextra -Werror=return-type)
target_link_options(main PRIVATE -Wl,-z,max-page-size=16384)
target_link_libraries(main
    log
    dl
)
