#include <android/log.h>
#include <dlfcn.h>
#include <cstdint>
#include <cstring>

#define TAG "VoxelSDLHost"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

using SDLInit = bool (*)(uint32_t);
using SDLCreateWindow = void* (*)(const char*, int, int, uint64_t);
using SDLPollEvent = bool (*)(void*);
using SDLDelay = void (*)(uint32_t);
using SDLDestroyWindow = void (*)(void*);
using SDLQuit = void (*)();
using SDLGetError = const char* (*)();
using SDLGetWindowProperties = uint32_t (*)(void*);
using SDLGetPointerProperty = void* (*)(uint32_t, const char*, void*);

using AttachWindow = bool (*)(void*);
using RenderWindow = bool (*)();
using DetachWindow = void (*)();

extern "C" __attribute__((visibility("default"))) int SDL_main(int argc, char** argv) {
    if (argc < 1 || !argv || !argv[0] || !argv[0][0]) {
        LOGE("Missing verified SDL3 runtime path.");
        return 20;
    }

    void* sdl = dlopen(argv[0], RTLD_NOW | RTLD_GLOBAL);
    if (!sdl) {
        LOGE("Could not open SDL3 runtime: %s", dlerror());
        return 21;
    }

    auto init = reinterpret_cast<SDLInit>(dlsym(sdl, "SDL_Init"));
    auto createWindow = reinterpret_cast<SDLCreateWindow>(dlsym(sdl, "SDL_CreateWindow"));
    auto pollEvent = reinterpret_cast<SDLPollEvent>(dlsym(sdl, "SDL_PollEvent"));
    auto delay = reinterpret_cast<SDLDelay>(dlsym(sdl, "SDL_Delay"));
    auto destroyWindow = reinterpret_cast<SDLDestroyWindow>(dlsym(sdl, "SDL_DestroyWindow"));
    auto quit = reinterpret_cast<SDLQuit>(dlsym(sdl, "SDL_Quit"));
    auto getError = reinterpret_cast<SDLGetError>(dlsym(sdl, "SDL_GetError"));
    auto getWindowProperties = reinterpret_cast<SDLGetWindowProperties>(dlsym(sdl, "SDL_GetWindowProperties"));
    auto getPointerProperty = reinterpret_cast<SDLGetPointerProperty>(dlsym(sdl, "SDL_GetPointerProperty"));

    if (!init || !createWindow || !pollEvent || !delay || !destroyWindow || !quit ||
        !getWindowProperties || !getPointerProperty) {
        LOGE("SDL3 runtime does not expose the required SDL 3.4 API.");
        dlclose(sdl);
        return 22;
    }

    if (!init(0x00000020u /* SDL_INIT_VIDEO */)) {
        LOGE("SDL_Init failed: %s", getError ? getError() : "unknown error");
        dlclose(sdl);
        return 23;
    }

    constexpr uint64_t SDL_WINDOW_VULKAN = 0x0000000010000000ull;
    void* window = createWindow("VoxelLauncher Android Game Host", 1280, 720, SDL_WINDOW_VULKAN);
    if (!window) {
        LOGE("SDL_CreateWindow failed: %s", getError ? getError() : "unknown error");
        quit();
        dlclose(sdl);
        return 24;
    }

    const uint32_t properties = getWindowProperties(window);
    void* nativeWindow = getPointerProperty(properties, "SDL.window.android.window", nullptr);
    auto attach = reinterpret_cast<AttachWindow>(dlsym(RTLD_DEFAULT, "voxelBridgeAttachWindow"));
    auto render = reinterpret_cast<RenderWindow>(dlsym(RTLD_DEFAULT, "voxelBridgeRenderNativeWindow"));
    auto detach = reinterpret_cast<DetachWindow>(dlsym(RTLD_DEFAULT, "voxelBridgeDetachWindow"));

    bool rendererReady = nativeWindow && attach && render && attach(nativeWindow);
    if (!rendererReady) {
        LOGE("SDL window created but Vulkan bridge could not attach to its ANativeWindow.");
    } else {
        LOGI("SDL3 Android window attached to Vulkan swapchain.");
    }

    alignas(8) uint64_t eventStorage[16]{};
    bool running = true;
    while (running) {
        while (pollEvent(eventStorage)) {
            const uint32_t eventType = static_cast<uint32_t>(eventStorage[0] & 0xffffffffu);
            if (eventType == 0x100u /* SDL_EVENT_QUIT */) running = false;
        }
        if (rendererReady && !render()) {
            LOGE("Vulkan frame submission/presentation failed.");
            rendererReady = false;
        }
        delay(16);
    }

    if (detach) detach();
    destroyWindow(window);
    quit();
    dlclose(sdl);
    return 0;
}
