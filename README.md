# VoxelLauncher

An original, landscape-first launcher for **Minecraft: Java Edition**.

## Targets
- Android
- Windows and Linux desktop

## Product scope
- Fetch the official Mojang Minecraft Java version manifest
- Select release, snapshot, and other manifest-listed versions
- Vanilla launch foundation
- Fabric and Forge installation (planned)
- Java runtime detection and management (planned)
- Basic memory allocation (planned)
- Original matte-black and metallic-gold landscape dashboard
- Android graphics backend selection design: Auto, Holy GL4ES, LTW, Freedreno, Zink, and Turnip

No Bedrock edition and no unrelated entertainment or social features.

## Version manifest
The app requests Mojang's public version manifest over HTTPS and displays version IDs and manifest types. When a version is selected, it also fetches that version's metadata and reads its Java major version, main class, client download URL/size, asset-index ID, and library count. These details are informational at this stage: downloading libraries, assets, and game files and launching the Java process are not implemented yet. Android internet permission is declared.

## Graphics backend notes
The renderer selector currently records an in-memory UI preference only. Native renderer libraries, GPU capability checks, driver packaging, and game-process integration are not implemented yet. Minecraft Java's normal desktop rendering path is OpenGL. Vulkan-related options such as Zink or Turnip require compatible native graphics components and supported devices; selecting a label alone does not enable Vulkan.

Renderer availability must be detected per Android GPU/device before launch. Desktop builds should use their supported desktop OpenGL path unless a separate backend is deliberately integrated.

## Design and compatibility
VoxelLauncher uses its own layout, branding, icons, and visual assets. It is not affiliated with Mojang or Microsoft. Minecraft files and account authentication must follow applicable official terms and APIs. Local/offline profiles must not be represented as authenticated Microsoft accounts or provide access to online services.

## Project structure
- `composeApp/` — shared Compose UI for Android and desktop
- `composeApp/src/commonMain/` — shared dashboard and Mojang manifest client
- `composeApp/src/androidMain/` — Android entry point
- `composeApp/src/desktopMain/` — desktop entry point

## Build status
Mojang version manifest and per-version metadata retrieval have been implemented in source. Build and runtime testing have not yet been run.
