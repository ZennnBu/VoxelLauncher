#include <jni.h>
#include <android/native_window_jni.h>
#include <android/native_window.h>
#include <android/log.h>
#include <vulkan/vulkan.h>
#include <dlfcn.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <cstdlib>
#include <mutex>
#include <string>
#include <thread>
#include <chrono>
#include <vector>

#define LOG_TAG "VoxelNativeBridge"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
std::mutex g_mutex;
ANativeWindow* g_window = nullptr;

struct VulkanState {
    VkInstance instance = VK_NULL_HANDLE;
    VkAndroidSurfaceKHR surface = VK_NULL_HANDLE;
    VkPhysicalDevice physical = VK_NULL_HANDLE;
    VkDevice device = VK_NULL_HANDLE;
    uint32_t queueFamily = UINT32_MAX;
    VkQueue queue = VK_NULL_HANDLE;
    VkSwapchainKHR swapchain = VK_NULL_HANDLE;
    VkFormat format = VK_FORMAT_UNDEFINED;
    VkExtent2D extent{};
    VkCommandPool commandPool = VK_NULL_HANDLE;
    std::vector<VkCommandBuffer> commands;
    VkSemaphore acquired = VK_NULL_HANDLE;
    VkSemaphore rendered = VK_NULL_HANDLE;
    bool ready = false;
} g_vk;

void destroyVulkan() {
    if (g_vk.device != VK_NULL_HANDLE) {
        vkDeviceWaitIdle(g_vk.device);
        if (g_vk.acquired) vkDestroySemaphore(g_vk.device, g_vk.acquired, nullptr);
        if (g_vk.rendered) vkDestroySemaphore(g_vk.device, g_vk.rendered, nullptr);
        if (g_vk.commandPool) vkDestroyCommandPool(g_vk.device, g_vk.commandPool, nullptr);
        if (g_vk.swapchain) vkDestroySwapchainKHR(g_vk.device, g_vk.swapchain, nullptr);
        vkDestroyDevice(g_vk.device, nullptr);
    }
    if (g_vk.surface && g_vk.instance) vkDestroySurfaceKHR(g_vk.instance, g_vk.surface, nullptr);
    if (g_vk.instance) vkDestroyInstance(g_vk.instance, nullptr);
    g_vk = VulkanState{};
}

bool hasDeviceExtension(VkPhysicalDevice device, const char* wanted) {
    uint32_t count = 0;
    if (vkEnumerateDeviceExtensionProperties(device, nullptr, &count, nullptr) != VK_SUCCESS) return false;
    std::vector<VkExtensionProperties> extensions(count);
    if (vkEnumerateDeviceExtensionProperties(device, nullptr, &count, extensions.data()) != VK_SUCCESS) return false;
    for (const auto& extension : extensions) if (std::strcmp(extension.extensionName, wanted) == 0) return true;
    return false;
}

bool createSwapchain(uint32_t width, uint32_t height) {
    VkSurfaceCapabilitiesKHR caps{};
    if (vkGetPhysicalDeviceSurfaceCapabilitiesKHR(g_vk.physical, g_vk.surface, &caps) != VK_SUCCESS) return false;
    if ((caps.supportedUsageFlags & VK_IMAGE_USAGE_TRANSFER_DST_BIT) == 0) return false;

    uint32_t formatCount = 0;
    if (vkGetPhysicalDeviceSurfaceFormatsKHR(g_vk.physical, g_vk.surface, &formatCount, nullptr) != VK_SUCCESS || !formatCount) return false;
    std::vector<VkSurfaceFormatKHR> formats(formatCount);
    vkGetPhysicalDeviceSurfaceFormatsKHR(g_vk.physical, g_vk.surface, &formatCount, formats.data());
    VkSurfaceFormatKHR selected = formats[0];
    for (const auto& f : formats) {
        if (f.format == VK_FORMAT_B8G8R8A8_UNORM || f.format == VK_FORMAT_R8G8B8A8_UNORM) { selected = f; break; }
    }

    VkExtent2D extent{};
    if (caps.currentExtent.width != UINT32_MAX) extent = caps.currentExtent;
    else {
        extent.width = std::max(caps.minImageExtent.width, std::min(width, caps.maxImageExtent.width));
        extent.height = std::max(caps.minImageExtent.height, std::min(height, caps.maxImageExtent.height));
    }
    if (!extent.width || !extent.height) return false;

    uint32_t imageCount = caps.minImageCount + 1;
    if (caps.maxImageCount && imageCount > caps.maxImageCount) imageCount = caps.maxImageCount;
    VkSwapchainCreateInfoKHR info{VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR};
    info.surface = g_vk.surface;
    info.minImageCount = imageCount;
    info.imageFormat = selected.format;
    info.imageColorSpace = selected.colorSpace;
    info.imageExtent = extent;
    info.imageArrayLayers = 1;
    info.imageUsage = VK_IMAGE_USAGE_TRANSFER_DST_BIT;
    info.imageSharingMode = VK_SHARING_MODE_EXCLUSIVE;
    info.preTransform = caps.currentTransform;
    const VkCompositeAlphaFlagBitsKHR alphaModes[] = {
        VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR,
        VK_COMPOSITE_ALPHA_PRE_MULTIPLIED_BIT_KHR,
        VK_COMPOSITE_ALPHA_POST_MULTIPLIED_BIT_KHR,
        VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR
    };
    info.compositeAlpha = VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR;
    for (const auto mode : alphaModes) {
        if ((caps.supportedCompositeAlpha & mode) != 0) {
            info.compositeAlpha = mode;
            break;
        }
    }
    info.presentMode = VK_PRESENT_MODE_FIFO_KHR;
    info.clipped = VK_TRUE;

    VkSwapchainKHR next = VK_NULL_HANDLE;
    if (vkCreateSwapchainKHR(g_vk.device, &info, nullptr, &next) != VK_SUCCESS) return false;
    if (g_vk.swapchain) vkDestroySwapchainKHR(g_vk.device, g_vk.swapchain, nullptr);
    g_vk.swapchain = next;
    g_vk.format = selected.format;
    g_vk.extent = extent;

    uint32_t actualCount = 0;
    if (vkGetSwapchainImagesKHR(g_vk.device, g_vk.swapchain, &actualCount, nullptr) != VK_SUCCESS) return false;
    std::vector<VkImage> images(actualCount);
    if (vkGetSwapchainImagesKHR(g_vk.device, g_vk.swapchain, &actualCount, images.data()) != VK_SUCCESS) return false;

    if (g_vk.commandPool) vkDestroyCommandPool(g_vk.device, g_vk.commandPool, nullptr);
    VkCommandPoolCreateInfo pool{VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO};
    pool.flags = VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT;
    pool.queueFamilyIndex = g_vk.queueFamily;
    if (vkCreateCommandPool(g_vk.device, &pool, nullptr, &g_vk.commandPool) != VK_SUCCESS) return false;

    g_vk.commands.resize(actualCount);
    VkCommandBufferAllocateInfo alloc{VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO};
    alloc.commandPool = g_vk.commandPool;
    alloc.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
    alloc.commandBufferCount = actualCount;
    if (vkAllocateCommandBuffers(g_vk.device, &alloc, g_vk.commands.data()) != VK_SUCCESS) return false;
    return true;
}

bool initializeVulkan(ANativeWindow* window) {
    destroyVulkan();
    const char* extensions[] = { VK_KHR_SURFACE_EXTENSION_NAME, VK_KHR_ANDROID_SURFACE_EXTENSION_NAME };
    VkApplicationInfo app{VK_STRUCTURE_TYPE_APPLICATION_INFO};
    app.pApplicationName = "VoxelLauncher";
    app.applicationVersion = 1;
    app.pEngineName = "Voxel Android Host";
    app.engineVersion = 1;
    app.apiVersion = VK_API_VERSION_1_0;
    VkInstanceCreateInfo instanceInfo{VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    instanceInfo.pApplicationInfo = &app;
    instanceInfo.enabledExtensionCount = 2;
    instanceInfo.ppEnabledExtensionNames = extensions;
    if (vkCreateInstance(&instanceInfo, nullptr, &g_vk.instance) != VK_SUCCESS) return false;

    VkAndroidSurfaceCreateInfoKHR surfaceInfo{VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR};
    surfaceInfo.window = window;
    if (vkCreateAndroidSurfaceKHR(g_vk.instance, &surfaceInfo, nullptr, &g_vk.surface) != VK_SUCCESS) return false;

    uint32_t physicalCount = 0;
    if (vkEnumeratePhysicalDevices(g_vk.instance, &physicalCount, nullptr) != VK_SUCCESS || !physicalCount) return false;
    std::vector<VkPhysicalDevice> devices(physicalCount);
    vkEnumeratePhysicalDevices(g_vk.instance, &physicalCount, devices.data());
    for (auto candidate : devices) {
        if (!hasDeviceExtension(candidate, VK_KHR_SWAPCHAIN_EXTENSION_NAME)) continue;
        uint32_t familyCount = 0;
        vkGetPhysicalDeviceQueueFamilyProperties(candidate, &familyCount, nullptr);
        std::vector<VkQueueFamilyProperties> families(familyCount);
        vkGetPhysicalDeviceQueueFamilyProperties(candidate, &familyCount, families.data());
        for (uint32_t i = 0; i < familyCount; ++i) {
            VkBool32 present = VK_FALSE;
            vkGetPhysicalDeviceSurfaceSupportKHR(candidate, i, g_vk.surface, &present);
            if ((families[i].queueFlags & VK_QUEUE_GRAPHICS_BIT) && present) {
                g_vk.physical = candidate;
                g_vk.queueFamily = i;
                break;
            }
        }
        if (g_vk.physical) break;
    }
    if (!g_vk.physical) return false;

    float priority = 1.0f;
    VkDeviceQueueCreateInfo queueInfo{VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO};
    queueInfo.queueFamilyIndex = g_vk.queueFamily;
    queueInfo.queueCount = 1;
    queueInfo.pQueuePriorities = &priority;
    const char* deviceExtensions[] = { VK_KHR_SWAPCHAIN_EXTENSION_NAME };
    VkDeviceCreateInfo deviceInfo{VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO};
    deviceInfo.queueCreateInfoCount = 1;
    deviceInfo.pQueueCreateInfos = &queueInfo;
    deviceInfo.enabledExtensionCount = 1;
    deviceInfo.ppEnabledExtensionNames = deviceExtensions;
    if (vkCreateDevice(g_vk.physical, &deviceInfo, nullptr, &g_vk.device) != VK_SUCCESS) return false;
    vkGetDeviceQueue(g_vk.device, g_vk.queueFamily, 0, &g_vk.queue);

    VkSemaphoreCreateInfo semaphoreInfo{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
    if (vkCreateSemaphore(g_vk.device, &semaphoreInfo, nullptr, &g_vk.acquired) != VK_SUCCESS) return false;
    if (vkCreateSemaphore(g_vk.device, &semaphoreInfo, nullptr, &g_vk.rendered) != VK_SUCCESS) return false;

    const int width = ANativeWindow_getWidth(window);
    const int height = ANativeWindow_getHeight(window);
    if (!createSwapchain(width, height)) return false;
    g_vk.ready = true;
    return true;
}

bool renderVulkanFrame() {
    if (!g_vk.ready) return false;
    uint32_t imageIndex = 0;
    VkResult acquired = vkAcquireNextImageKHR(g_vk.device, g_vk.swapchain, UINT64_MAX, g_vk.acquired, VK_NULL_HANDLE, &imageIndex);
    if (acquired == VK_ERROR_OUT_OF_DATE_KHR) {
        return createSwapchain(g_vk.extent.width, g_vk.extent.height);
    }
    if (acquired != VK_SUCCESS && acquired != VK_SUBOPTIMAL_KHR) return false;

    VkCommandBuffer command = g_vk.commands[imageIndex];
    vkResetCommandBuffer(command, 0);
    VkCommandBufferBeginInfo begin{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
    begin.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    if (vkBeginCommandBuffer(command, &begin) != VK_SUCCESS) return false;

    uint32_t imageCount = 0;
    vkGetSwapchainImagesKHR(g_vk.device, g_vk.swapchain, &imageCount, nullptr);
    std::vector<VkImage> images(imageCount);
    vkGetSwapchainImagesKHR(g_vk.device, g_vk.swapchain, &imageCount, images.data());
    VkImage image = images[imageIndex];

    VkImageMemoryBarrier toTransfer{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
    toTransfer.oldLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    toTransfer.newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    toTransfer.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
    toTransfer.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
    toTransfer.image = image;
    toTransfer.subresourceRange.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT;
    toTransfer.subresourceRange.levelCount = 1;
    toTransfer.subresourceRange.layerCount = 1;
    toTransfer.dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
    vkCmdPipelineBarrier(command, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, 0,
        0, nullptr, 0, nullptr, 1, &toTransfer);

    VkClearColorValue clear{{0.035f, 0.055f, 0.09f, 1.0f}};
    VkImageSubresourceRange range{};
    range.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT;
    range.levelCount = 1;
    range.layerCount = 1;
    vkCmdClearColorImage(command, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, &clear, 1, &range);

    VkImageMemoryBarrier toPresent{VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
    toPresent.oldLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    toPresent.newLayout = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;
    toPresent.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
    toPresent.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
    toPresent.image = image;
    toPresent.subresourceRange = range;
    toPresent.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
    vkCmdPipelineBarrier(command, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, 0,
        0, nullptr, 0, nullptr, 1, &toPresent);
    if (vkEndCommandBuffer(command) != VK_SUCCESS) return false;

    VkPipelineStageFlags waitStage = VK_PIPELINE_STAGE_TRANSFER_BIT;
    VkSubmitInfo submit{VK_STRUCTURE_TYPE_SUBMIT_INFO};
    submit.waitSemaphoreCount = 1;
    submit.pWaitSemaphores = &g_vk.acquired;
    submit.pWaitDstStageMask = &waitStage;
    submit.commandBufferCount = 1;
    submit.pCommandBuffers = &command;
    submit.signalSemaphoreCount = 1;
    submit.pSignalSemaphores = &g_vk.rendered;
    if (vkQueueSubmit(g_vk.queue, 1, &submit, VK_NULL_HANDLE) != VK_SUCCESS) return false;

    VkPresentInfoKHR present{VK_STRUCTURE_TYPE_PRESENT_INFO_KHR};
    present.waitSemaphoreCount = 1;
    present.pWaitSemaphores = &g_vk.rendered;
    present.swapchainCount = 1;
    present.pSwapchains = &g_vk.swapchain;
    present.pImageIndices = &imageIndex;
    VkResult result = vkQueuePresentKHR(g_vk.queue, &present);
    vkQueueWaitIdle(g_vk.queue);
    if (result == VK_ERROR_OUT_OF_DATE_KHR || result == VK_SUBOPTIMAL_KHR) {
        return createSwapchain(g_vk.extent.width, g_vk.extent.height);
    }
    return result == VK_SUCCESS;
}

std::string openAlPlayback(const std::string& directory) {
    const std::string cxxPath = directory + "/libc++_shared.so";
    const std::string oboePath = directory + "/liboboe.so";
    const std::string openAlPath = directory + "/libopenal.so";
    void* cxx = dlopen(cxxPath.c_str(), RTLD_NOW | RTLD_GLOBAL);
    void* oboe = dlopen(oboePath.c_str(), RTLD_NOW | RTLD_GLOBAL);
    void* al = dlopen(openAlPath.c_str(), RTLD_NOW | RTLD_GLOBAL);
    if (!al) return std::string("OpenAL load failed: ") + dlerror();

    using OpenDevice = void* (*)(const char*);
    using CreateContext = void* (*)(void*, const int*);
    using MakeCurrent = char (*)(void*);
    using DestroyContext = void (*)(void*);
    using CloseDevice = char (*)(void*);
    using GenBuffers = void (*)(int, unsigned int*);
    using DeleteBuffers = void (*)(int, const unsigned int*);
    using BufferData = void (*)(unsigned int, int, const void*, int, int);
    using GenSources = void (*)(int, unsigned int*);
    using DeleteSources = void (*)(int, const unsigned int*);
    using Sourcei = void (*)(unsigned int, int, int);
    using SourcePlay = void (*)(unsigned int);
    using GetSourcei = void (*)(unsigned int, int, int*);

    auto sym = [&](const char* name) { return dlsym(al, name); };
    auto openDevice = reinterpret_cast<OpenDevice>(sym("alcOpenDevice"));
    auto createContext = reinterpret_cast<CreateContext>(sym("alcCreateContext"));
    auto makeCurrent = reinterpret_cast<MakeCurrent>(sym("alcMakeContextCurrent"));
    auto destroyContext = reinterpret_cast<DestroyContext>(sym("alcDestroyContext"));
    auto closeDevice = reinterpret_cast<CloseDevice>(sym("alcCloseDevice"));
    auto genBuffers = reinterpret_cast<GenBuffers>(sym("alGenBuffers"));
    auto deleteBuffers = reinterpret_cast<DeleteBuffers>(sym("alDeleteBuffers"));
    auto bufferData = reinterpret_cast<BufferData>(sym("alBufferData"));
    auto genSources = reinterpret_cast<GenSources>(sym("alGenSources"));
    auto deleteSources = reinterpret_cast<DeleteSources>(sym("alDeleteSources"));
    auto sourcei = reinterpret_cast<Sourcei>(sym("alSourcei"));
    auto sourcePlay = reinterpret_cast<SourcePlay>(sym("alSourcePlay"));
    auto getSourcei = reinterpret_cast<GetSourcei>(sym("alGetSourcei"));
    if (!openDevice || !createContext || !makeCurrent || !destroyContext || !closeDevice ||
        !genBuffers || !deleteBuffers || !bufferData || !genSources || !deleteSources ||
        !sourcei || !sourcePlay || !getSourcei) {
        dlclose(al); if (oboe) dlclose(oboe); if (cxx) dlclose(cxx);
        return "OpenAL library is missing required ALC/AL entry points.";
    }

    setenv("ALSOFT_DRIVERS", "opensl", 1);
    void* device = openDevice(nullptr);
    if (!device) {
        dlclose(al); if (oboe) dlclose(oboe); if (cxx) dlclose(cxx);
        return "OpenAL could not open the Android default audio device.";
    }
    void* context = createContext(device, nullptr);
    if (!context || !makeCurrent(context)) {
        if (context) destroyContext(context);
        closeDevice(device);
        dlclose(al); if (oboe) dlclose(oboe); if (cxx) dlclose(cxx);
        return "OpenAL device opened but context activation failed.";
    }

    constexpr int sampleRate = 44100;
    constexpr int sampleCount = sampleRate / 2;
    std::vector<int16_t> samples(sampleCount);
    for (int i = 0; i < sampleCount; ++i) {
        const double t = static_cast<double>(i) / sampleRate;
        samples[i] = static_cast<int16_t>(std::sin(2.0 * 3.141592653589793 * 660.0 * t) * 5000.0);
    }
    unsigned int buffer = 0, source = 0;
    genBuffers(1, &buffer);
    bufferData(buffer, 0x1101, samples.data(), static_cast<int>(samples.size() * sizeof(int16_t)), sampleRate);
    genSources(1, &source);
    sourcei(source, 0x1009, static_cast<int>(buffer));
    sourcePlay(source);
    std::this_thread::sleep_for(std::chrono::milliseconds(120));
    int state = 0;
    getSourcei(source, 0x1010, &state);
    const bool played = state == 0x1012 || state == 0x1013;
    deleteSources(1, &source);
    deleteBuffers(1, &buffer);
    makeCurrent(nullptr);
    destroyContext(context);
    closeDevice(device);
    dlclose(al); if (oboe) dlclose(oboe); if (cxx) dlclose(cxx);
    return played ? "OpenAL device/context opened and test tone entered playback." :
                    "OpenAL device/context opened, but playback state was not confirmed.";
}
}

extern "C" __attribute__((visibility("default"))) bool voxelBridgeAttachWindow(ANativeWindow* window) {
    if (!window) return false;
    std::lock_guard<std::mutex> lock(g_mutex);
    ANativeWindow_acquire(window);
    if (g_window) ANativeWindow_release(g_window);
    g_window = window;
    const bool ok = initializeVulkan(g_window);
    if (!ok) destroyVulkan();
    return ok;
}

extern "C" __attribute__((visibility("default"))) bool voxelBridgeRenderNativeWindow() {
    std::lock_guard<std::mutex> lock(g_mutex);
    return renderVulkanFrame();
}

extern "C" __attribute__((visibility("default"))) void voxelBridgeDetachWindow() {
    std::lock_guard<std::mutex> lock(g_mutex);
    destroyVulkan();
    if (g_window) ANativeWindow_release(g_window);
    g_window = nullptr;
}

extern "C" __attribute__((visibility("default"))) void voxelBridgeSetGrabbing(bool enabled) {
    using GetMouseFocus = void* (*)();
    using SetMouseGrab = bool (*)(void*, bool);
    using SetRelativeMode = bool (*)(void*, bool);
    auto getFocus = reinterpret_cast<GetMouseFocus>(dlsym(RTLD_DEFAULT, "SDL_GetMouseFocus"));
    auto setGrab = reinterpret_cast<SetMouseGrab>(dlsym(RTLD_DEFAULT, "SDL_SetWindowMouseGrab"));
    auto setRelative = reinterpret_cast<SetRelativeMode>(dlsym(RTLD_DEFAULT, "SDL_SetWindowRelativeMouseMode"));
    void* window = getFocus ? getFocus() : nullptr;
    if (window && setGrab) setGrab(window, enabled);
    if (window && setRelative) setRelative(window, enabled);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_zennbu_voxellauncher_AndroidNativeBridge_nativeSetSurface(JNIEnv* env, jclass, jobject surface) {
    std::lock_guard<std::mutex> lock(g_mutex);
    ANativeWindow* next = ANativeWindow_fromSurface(env, surface);
    if (!next) return JNI_FALSE;
    if (g_window) ANativeWindow_release(g_window);
    g_window = next;
    const bool ok = initializeVulkan(g_window);
    if (!ok) {
        LOGE("Vulkan surface/swapchain initialization failed");
        destroyVulkan();
    }
    return ok ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_zennbu_voxellauncher_AndroidNativeBridge_nativeRenderFrame(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return renderVulkanFrame() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_zennbu_voxellauncher_AndroidNativeBridge_nativeDestroySurface(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    destroyVulkan();
    if (g_window) ANativeWindow_release(g_window);
    g_window = nullptr;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_zennbu_voxellauncher_AndroidNativeBridge_nativeOpenAlPlaybackTest(JNIEnv* env, jclass, jstring directory) {
    const char* chars = env->GetStringUTFChars(directory, nullptr);
    std::string result = openAlPlayback(chars ? chars : "");
    if (chars) env->ReleaseStringUTFChars(directory, chars);
    return env->NewStringUTF(result.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_org_lwjgl_glfw_CallbackBridge_nativeSetGrabbing(JNIEnv*, jclass, jboolean enabled) {
    voxelBridgeSetGrabbing(enabled == JNI_TRUE);
}
