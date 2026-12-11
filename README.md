# VoxelLauncher

An original, landscape-first launcher for **Minecraft: Java Edition**.

## Targets
- Android
- Windows and Linux desktop

## Product scope
- Official Minecraft Java version manifest and game installation
- Vanilla launch
- Fabric and Forge installation
- Java runtime detection and management
- Basic memory allocation
- Original matte-black and metallic-gold landscape dashboard
- Android graphics backend selection design: Auto, Holy GL4ES, LTW, Freedreno, Zink, and Turnip

No Bedrock edition and no unrelated entertainment or social features.

## Graphics backend notes
The renderer selector currently records an in-memory UI preference only. Native renderer libraries, GPU capability checks, driver packaging, and game-process integration are not implemented yet. Minecraft Java's normal desktop rendering path is OpenGL. Vulkan-related options such as Zink or Turnip require compatible native graphics components and supported devices; selecting a label alone does not enable Vulkan.

Renderer availability must be detected per Android GPU/device before launch. Desktop builds should use their supported desktop OpenGL path unless a separate backend is deliberately integrated.

## Design and compatibility
VoxelLauncher uses its own layout, branding, icons, and visual assets. It is not affiliated with Mojang or Microsoft. Minecraft files and account authentication must follow applicable official terms and APIs. Local/offline profiles must not be represented as authenticated Microsoft accounts or provide access to online services.

## Project structure
- `composeApp/` — shared Compose UI for Android and desktop
- `composeApp/src/commonMain/` — shared dashboard
- `composeApp/src/androidMain/` — Android entry point
- `composeApp/src/desktopMain/` — desktop entry point

## Build status
Initial project scaffold with renderer-selection UI. Build has not been run yet.
