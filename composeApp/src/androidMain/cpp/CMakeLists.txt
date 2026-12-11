cmake_minimum_required(VERSION 3.22.1)
project(voxel_android_bridge LANGUAGES C CXX)

include(FetchContent)

# Pinned Android GLFW backend and its required MojoExec surface/driver helper.
set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
set(GLFW_BUILD_ANDROID ON CACHE BOOL "" FORCE)
set(GLFW_BUILD_X11 OFF CACHE BOOL "" FORCE)
set(GLFW_BUILD_WAYLAND OFF CACHE BOOL "" FORCE)
set(GLFW_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(GLFW_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(GLFW_BUILD_DOCS OFF CACHE BOOL "" FORCE)
set(GLFW_INSTALL OFF CACHE BOOL "" FORCE)

FetchContent_Declare(mojoexec
    GIT_REPOSITORY https://github.com/MojoLauncher/mojoexec.git
    GIT_TAG 9ec4b836e93900135bad823eaac16ebc81cf6b98
    GIT_SHALLOW FALSE
)
FetchContent_MakeAvailable(mojoexec)

# The pinned MojoExec revision uses bool/true/false in fake_dlfcn.c
# without including stdbool.h. Patch only the fetched build-tree source so the
# upstream repository remains untouched and the C translation unit is valid.
set(_mojoexec_fake_dlfcn "${mojoexec_SOURCE_DIR}/driver_helper/fake_dlfcn.c")
file(READ "${_mojoexec_fake_dlfcn}" _mojoexec_fake_dlfcn_content)
if(NOT _mojoexec_fake_dlfcn_content MATCHES "#include <stdbool.h>")
    file(WRITE "${_mojoexec_fake_dlfcn}" "#include <stdbool.h>\n${_mojoexec_fake_dlfcn_content}")
endif()

FetchContent_Declare(glfw
    GIT_REPOSITORY https://github.com/MojoLauncher/glfw.git
    GIT_TAG 7a6c6ceb51f20cd0db84dec2914ac1a0237051f6
    GIT_SHALLOW FALSE
)
FetchContent_MakeAvailable(glfw)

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
    glfw
    mojoexec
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
