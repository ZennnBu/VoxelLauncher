# VoxelLauncher — Android Edition

An original, landscape-first launcher for **Minecraft: Java Edition on Android**.

> Current development target: Android only. Windows, Linux and macOS builds are paused. Desktop source files may remain in the repository, but they are not included in the Android Gradle targets or CI build.

## Android project setup

- Kotlin Multiplatform + Compose UI, with Android as the only configured target.
- Android application ID: `com.zennbu.voxellauncher`
- Minimum Android API: 26
- Compile / target SDK: 35
- Landscape-first launcher interface with an original matte-black and metallic-gold design.
- Android app-private storage for game data, profiles, runtimes and installed content.

## Launcher features implemented in source

- Official Mojang version manifest and version metadata browsing.
- Minecraft client, libraries, asset index and asset downloads with size / SHA-1 verification.
- Safe native archive extraction and installation progress reporting.
- Microsoft device-code sign-in flow foundations, Xbox / XSTS exchange, Minecraft Services profile and Java entitlement checks.
- Secure Android refresh-token storage using Android Keystore-backed AES-GCM encrypted preferences.
- Modrinth search and installation sections for mods and resource packs.
- Modrinth `.mrpack` import, SHA-512 verification, isolated profiles, profile rename / delete and active profile management.
- Fabric metadata/profile and library installation foundations.
- Forge installer download and compatibility foundations.
- Android device diagnostics: Android version, ABI, RAM, storage and GPU / graphics information.
- Android Java Runtime Manager UI for Java 17, 21 and 25 with verified package downloads, safe extraction, install progress, cancellation and startup smoke tests. Successful startup validation is persisted locally and rechecked against the installed runtime files after app restarts.
- Android SurfaceView host with lifecycle-safe callbacks, pointer normalization, multi-touch IDs, mouse-wheel input and Android-to-GLFW key/button mapping groundwork.
- Android EGL window-surface session with OpenGL ES 3 preference and ES 2 fallback; this creates an EGL context but is not a GLFW/LWJGL renderer.
- Native dependency graph planning, ABI normalization, SHA-256-gated library loading and renderer package validation groundwork.

## Important Android limitations

**Minecraft Java gameplay is not yet ready to launch on Android.** Installing a Java runtime alone is not enough. A compatible Android LWJGL build, GLFW surface/window and input bridge, OpenAL audio backend, supported graphics driver packages, and end-to-end game launch integration are still required.

- Android PLAY remains disabled until the required runtime and native components are genuinely verified.
- The Android input adapter produces GLFW-compatible event identifiers, but there is still no native GLFW event queue or Android LWJGL bridge.
- EGL context creation is available as a low-level Android surface primitive; Minecraft does not yet render through it.
- Loading a native library is not proof that rendering or audio playback works.
- Auto renderer selection is the safe default. Other renderers must remain unavailable until their real native packages and device compatibility are verified.
- Fabric and Forge compatibility must be tested on-device and across supported Minecraft versions.
- Physical Android device testing is still required.

## Build

GitHub Actions builds **only the Android debug APK**:

```bash
gradle :composeApp:assembleDebug --stacktrace
```

The workflow uploads the APK as the `VoxelLauncher-Android-debug` artifact after a successful build.

No desktop compile or desktop package is part of the current CI workflow.

## Project structure

- `composeApp/src/commonMain/` — shared launcher models and Compose UI.
- `composeApp/src/androidMain/` — Android application entry point, storage, runtime and platform integrations.
- `composeApp/src/desktopMain/` — retained legacy desktop source; currently excluded from configured targets and builds.

## Design, accounts and compatibility

VoxelLauncher uses its own layout, branding, icons and visual assets. It is not affiliated with Mojang or Microsoft. Microsoft authentication uses official service endpoints; the developer must configure a public Microsoft Entra application Client ID. No client secret should be embedded in the app.

Minecraft files and account authentication must follow applicable official terms and APIs. Local/offline profiles must not be represented as authenticated Microsoft accounts or provide access to online services.


## Android rendering groundwork (current)

The Android-only native window path now includes a dedicated EGL render thread,
surface resize handling, frame scheduling, context-loss recovery, and OpenGL
capability queries. These are infrastructure primitives only: no Android
LWJGL/GLFW bridge, native event queue, Minecraft render loop, or Android
graphics translation binaries are bundled yet.

Native launch preflight combines ABI/API dependency ordering with native
artifact hash/source compatibility checks. It deliberately blocks Minecraft
launch while Android JVM/LWJGL/GLFW/OpenAL/graphics components are missing or
unverified. OpenAL library loading alone is not treated as working audio;
device/context and playback validation are still outstanding.

The debug APK workflow can produce an installable launcher APK for UI and
runtime-manager testing. It does not mean Minecraft gameplay is ready.
