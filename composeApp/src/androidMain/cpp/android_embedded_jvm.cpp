#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <unistd.h>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <string>
#include <thread>
#include <utility>
#include <vector>

#define JVM_TAG "VoxelEmbeddedJvm"
#define JVM_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, JVM_TAG, __VA_ARGS__)
#define JVM_LOGI(...) __android_log_print(ANDROID_LOG_INFO, JVM_TAG, __VA_ARGS__)

namespace {
using CreateJavaVM = jint (*)(JavaVM**, JNIEnv**, void*);
std::mutex g_mutex;
std::thread g_worker;
JavaVM* g_vm = nullptr;
jobject g_mainThread = nullptr;
std::string g_status = "IDLE";
bool g_running = false;
bool g_stopRequested = false;

std::string readString(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

std::vector<std::string> readArray(JNIEnv* env, jobjectArray values) {
    std::vector<std::string> result;
    if (!values) return result;
    const jsize count = env->GetArrayLength(values);
    result.reserve(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        auto item = static_cast<jstring>(env->GetObjectArrayElement(values, i));
        result.push_back(readString(env, item));
        if (item) env->DeleteLocalRef(item);
    }
    return result;
}

void setStatus(const std::string& status, bool running) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_status = status;
    g_running = running;
}

void runJvm(std::string jvmPath, std::vector<std::string> vmArgs,
            std::string classpath, std::string mainClass,
            std::vector<std::string> gameArgs, std::string workingDirectory,
            std::string nativeDirectory) {
    setStatus("LOADING_JVM", true);
    if (!workingDirectory.empty() && chdir(workingDirectory.c_str()) != 0) {
        setStatus("ERROR: Could not set Minecraft working directory.", false);
        return;
    }

    const char* oldLd = std::getenv("LD_LIBRARY_PATH");
    std::string ldPath = nativeDirectory;
    if (oldLd && *oldLd) ldPath += ":" + std::string(oldLd);
    if (!nativeDirectory.empty()) setenv("LD_LIBRARY_PATH", ldPath.c_str(), 1);
    if (!nativeDirectory.empty()) setenv("JAVA_LIBRARY_PATH", nativeDirectory.c_str(), 1);

    void* handle = dlopen(jvmPath.c_str(), RTLD_NOW | RTLD_GLOBAL);
    if (!handle) {
        const char* error = dlerror();
        setStatus(std::string("ERROR: libjvm load failed: ") + (error ? error : "unknown"), false);
        return;
    }
    auto createVm = reinterpret_cast<CreateJavaVM>(dlsym(handle, "JNI_CreateJavaVM"));
    if (!createVm) {
        const char* error = dlerror();
        setStatus(std::string("ERROR: JNI_CreateJavaVM missing: ") + (error ? error : "unknown"), false);
        dlclose(handle);
        return;
    }

    std::vector<std::string> optionStorage;
    optionStorage.reserve(vmArgs.size() + 3);
    for (size_t i = 0; i < vmArgs.size(); ++i) {
        if (vmArgs[i] == "-cp" || vmArgs[i] == "-classpath" || vmArgs[i] == "--class-path") {
            if (i + 1 < vmArgs.size()) ++i;
            continue;
        }
        if (vmArgs[i].rfind("-Djava.class.path=", 0) == 0 ||
            vmArgs[i].rfind("-Djava.library.path=", 0) == 0 ||
            vmArgs[i].rfind("-Duser.dir=", 0) == 0) continue;
        optionStorage.push_back(vmArgs[i]);
    }
    optionStorage.push_back("-Djava.class.path=" + classpath);
    optionStorage.push_back("-Djava.library.path=" + nativeDirectory);
    optionStorage.push_back("-Duser.dir=" + workingDirectory);

    std::vector<JavaVMOption> options(optionStorage.size());
    for (size_t i = 0; i < optionStorage.size(); ++i) {
        options[i].optionString = optionStorage[i].data();
        options[i].extraInfo = nullptr;
    }
    JavaVMInitArgs initArgs{};
    initArgs.version = JNI_VERSION_1_6;
    initArgs.nOptions = static_cast<jint>(options.size());
    initArgs.options = options.data();
    initArgs.ignoreUnrecognized = JNI_TRUE;

    JavaVM* vm = nullptr;
    JNIEnv* env = nullptr;
    const jint created = createVm(&vm, &env, &initArgs);
    if (created != JNI_OK || !vm || !env) {
        setStatus("ERROR: JNI_CreateJavaVM failed with code " + std::to_string(created), false);
        dlclose(handle);
        return;
    }
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_vm = vm;
        g_status = "JVM_STARTED";
    }

    jclass threadClass = env->FindClass("java/lang/Thread");
    jmethodID currentThread = threadClass ? env->GetStaticMethodID(threadClass, "currentThread", "()Ljava/lang/Thread;") : nullptr;
    jobject localThread = currentThread ? env->CallStaticObjectMethod(threadClass, currentThread) : nullptr;
    if (localThread) {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_mainThread = env->NewGlobalRef(localThread);
        env->DeleteLocalRef(localThread);
    }

    std::string slashName = mainClass;
    for (char& c : slashName) if (c == '.') c = '/';
    jclass mainType = env->FindClass(slashName.c_str());
    jmethodID mainMethod = mainType ? env->GetStaticMethodID(mainType, "main", "([Ljava/lang/String;)V") : nullptr;
    bool success = false;
    if (mainMethod) {
        jclass stringClass = env->FindClass("java/lang/String");
        jobjectArray args = stringClass ? env->NewObjectArray(static_cast<jsize>(gameArgs.size()), stringClass, nullptr) : nullptr;
        if (args) {
            for (size_t i = 0; i < gameArgs.size(); ++i) {
                jstring arg = env->NewStringUTF(gameArgs[i].c_str());
                env->SetObjectArrayElement(args, static_cast<jsize>(i), arg);
                env->DeleteLocalRef(arg);
            }
            setStatus("GAME_MAIN_RUNNING", true);
            env->CallStaticVoidMethod(mainType, mainMethod, args);
            success = !env->ExceptionCheck();
            if (!success) {
                env->ExceptionDescribe();
                env->ExceptionClear();
            }
            env->DeleteLocalRef(args);
        }
    } else if (env->ExceptionCheck()) {
        env->ExceptionDescribe();
        env->ExceptionClear();
    }
    if (mainType) env->DeleteLocalRef(mainType);
    if (threadClass) env->DeleteLocalRef(threadClass);

    {
        std::lock_guard<std::mutex> lock(g_mutex);
        if (g_mainThread) {
            env->DeleteGlobalRef(g_mainThread);
            g_mainThread = nullptr;
        }
        g_vm = nullptr;
    }
    const jint destroyed = vm->DestroyJavaVM();
    dlclose(handle);
    bool wasStopped = false;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        wasStopped = g_stopRequested;
        g_stopRequested = false;
    }
    setStatus(success ? "FINISHED" :
        (wasStopped ? "STOPPED" : "ERROR: Minecraft main class did not start successfully."),
        false);
    JVM_LOGI("Embedded JVM ended (DestroyJavaVM=%d)", destroyed);
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_zennbu_voxellauncher_AndroidEmbeddedJvm_nativeStart(
    JNIEnv* env, jclass, jstring jvmPath, jobjectArray vmArgs, jstring classpath,
    jstring mainClass, jobjectArray gameArgs, jstring workingDirectory, jstring nativeDirectory) {
    std::string path = readString(env, jvmPath);
    std::string cp = readString(env, classpath);
    std::string main = readString(env, mainClass);
    std::string work = readString(env, workingDirectory);
    std::string natives = readString(env, nativeDirectory);
    auto vmOptions = readArray(env, vmArgs);
    auto appArgs = readArray(env, gameArgs);
    if (path.empty() || cp.empty() || main.empty() || work.empty() || natives.empty()) return JNI_FALSE;

    std::thread previous;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        if (g_running) return JNI_FALSE;
        if (g_worker.joinable()) previous = std::move(g_worker);
    }
    if (previous.joinable()) previous.join();
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        if (g_running) return JNI_FALSE;
        g_stopRequested = false;
        g_status = "QUEUED";
        g_running = true;
        g_worker = std::thread(runJvm, std::move(path), std::move(vmOptions), std::move(cp),
            std::move(main), std::move(appArgs), std::move(work), std::move(natives));
    }
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_zennbu_voxellauncher_AndroidEmbeddedJvm_nativeRequestStop(JNIEnv*, jclass) {
    JavaVM* vm = nullptr;
    jobject mainThread = nullptr;
    JNIEnv* env = nullptr;
    bool attached = false;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        g_stopRequested = true;
        if (g_running) g_status = "STOP_REQUESTED";
        vm = g_vm;
        if (!vm) return;
        if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) == JNI_EDETACHED) {
            if (vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return;
            attached = true;
        }
        if (g_mainThread) mainThread = env->NewLocalRef(g_mainThread);
    }
    if (!mainThread) {
        if (attached) vm->DetachCurrentThread();
        return;
    }
    jclass threadClass = env->GetObjectClass(mainThread);
    jmethodID interrupt = threadClass ? env->GetMethodID(threadClass, "interrupt", "()V") : nullptr;
    if (interrupt) env->CallVoidMethod(mainThread, interrupt);
    if (threadClass) env->DeleteLocalRef(threadClass);
    env->DeleteLocalRef(mainThread);
    if (attached) vm->DetachCurrentThread();
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_zennbu_voxellauncher_AndroidEmbeddedJvm_nativeStatus(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return env->NewStringUTF(g_status.c_str());
}
