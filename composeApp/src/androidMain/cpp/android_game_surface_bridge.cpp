#include <jni.h>
#include <android/native_window_jni.h>
#include <android/native_window.h>
#include <mutex>
#include <deque>
#include <cstdint>

namespace {
struct GameInputEvent {
    int type;
    int a;
    int b;
    int c;
    float x;
    float y;
};
std::mutex g_gameMutex;
ANativeWindow* g_gameWindow = nullptr;
std::deque<GameInputEvent> g_gameEvents;
constexpr size_t kMaxQueuedEvents = 512;

void enqueue(const GameInputEvent& event) {
    std::lock_guard<std::mutex> lock(g_gameMutex);
    if (g_gameEvents.size() >= kMaxQueuedEvents) g_gameEvents.pop_front();
    g_gameEvents.push_back(event);
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_zennbu_voxellauncher_AndroidGameNativeBridge_nativeAttachSurface(
    JNIEnv* env, jclass, jobject surface) {
    ANativeWindow* next = ANativeWindow_fromSurface(env, surface);
    if (!next) return JNI_FALSE;
    std::lock_guard<std::mutex> lock(g_gameMutex);
    if (g_gameWindow) ANativeWindow_release(g_gameWindow);
    g_gameWindow = next;
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_zennbu_voxellauncher_AndroidGameNativeBridge_nativeDetachSurface(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(g_gameMutex);
    if (g_gameWindow) ANativeWindow_release(g_gameWindow);
    g_gameWindow = nullptr;
    g_gameEvents.clear();
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_zennbu_voxellauncher_AndroidGameNativeBridge_nativeSurfaceSize(JNIEnv* env, jclass) {
    jint values[2] = {0, 0};
    {
        std::lock_guard<std::mutex> lock(g_gameMutex);
        if (g_gameWindow) {
            values[0] = ANativeWindow_getWidth(g_gameWindow);
            values[1] = ANativeWindow_getHeight(g_gameWindow);
        }
    }
    jintArray result = env->NewIntArray(2);
    if (result) env->SetIntArrayRegion(result, 0, 2, values);
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_zennbu_voxellauncher_AndroidGameNativeBridge_nativeQueuePointer(
    JNIEnv*, jclass, jint action, jfloat x, jfloat y, jint pointerId, jint button) {
    enqueue(GameInputEvent{1, action, pointerId, button, x, y});
}

extern "C" JNIEXPORT void JNICALL
Java_com_zennbu_voxellauncher_AndroidGameNativeBridge_nativeQueueKey(
    JNIEnv*, jclass, jint keyCode, jint action, jint unicodeChar) {
    enqueue(GameInputEvent{2, keyCode, action, unicodeChar, 0.0f, 0.0f});
}

extern "C" JNIEXPORT void JNICALL
Java_com_zennbu_voxellauncher_AndroidGameNativeBridge_nativeQueueScroll(
    JNIEnv*, jclass, jfloat horizontal, jfloat vertical) {
    enqueue(GameInputEvent{3, 0, 0, 0, horizontal, vertical});
}

extern "C" JNIEXPORT jlongArray JNICALL
Java_com_zennbu_voxellauncher_AndroidGameNativeBridge_nativePollInputEvent(JNIEnv* env, jclass) {
    GameInputEvent event{};
    {
        std::lock_guard<std::mutex> lock(g_gameMutex);
        if (g_gameEvents.empty()) return nullptr;
        event = g_gameEvents.front();
        g_gameEvents.pop_front();
    }
    const jlong values[6] = {
        static_cast<jlong>(event.type),
        static_cast<jlong>(event.a),
        static_cast<jlong>(event.b),
        static_cast<jlong>(event.c),
        static_cast<jlong>(event.x * 1000.0f),
        static_cast<jlong>(event.y * 1000.0f)
    };
    jlongArray result = env->NewLongArray(6);
    if (result) env->SetLongArrayRegion(result, 0, 6, values);
    return result;
}
