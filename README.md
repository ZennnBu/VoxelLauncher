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

No Bedrock edition and no unrelated entertainment or social features.

## Design and compatibility
VoxelLauncher uses its own layout, branding, icons, and visual assets. It is not affiliated with Mojang or Microsoft. Minecraft files and account authentication must follow applicable official terms and APIs. Local/offline profiles must not be represented as authenticated Microsoft accounts or provide access to online services.

## Project structure
- `composeApp/` — shared Compose UI for Android and desktop
- `composeApp/src/commonMain/` — shared dashboard
- `composeApp/src/androidMain/` — Android entry point
- `composeApp/src/desktopMain/` — desktop entry point

## Build status
Initial project scaffold. Build has not been run yet.
