# VoxelLauncher

An original, landscape-first launcher for **Minecraft: Java Edition**.

## Targets
- Android
- Windows, Linux, and macOS desktop

## Product scope
- Fetch the official Mojang Minecraft Java version manifest
- Select release, snapshot, and other manifest-listed versions
- Vanilla launch foundation
- Fabric and Forge installation (planned)
- Java runtime detection and management (planned)
- Configurable minimum and maximum heap memory controls
- Original matte-black and metallic-gold landscape dashboard
- Android graphics backend selection design: Auto, Holy GL4ES, LTW, Freedreno, Zink, and Turnip

No Bedrock edition and no unrelated entertainment or social features.

## Version manifest
The app requests Mojang's public version manifest over HTTPS and displays version IDs and manifest types. When a version is selected, it reads Java requirements, client artifact metadata, OS/architecture-filtered libraries, native classifiers, asset-index metadata, and asset object hashes/URLs/sizes. Platform detection is implemented for Android and desktop OSes. Mojang JVM/game argument templates (modern and legacy metadata formats) are parsed, and a platform-neutral launch-preparation helper resolves standard placeholders when supplied with a valid account session and installed paths. A platform-specific download engine now streams client, library, asset-index, and asset-object files into the launcher directory, reports byte progress, checks expected file sizes and SHA-1 hashes when provided, and safely extracts native ZIP archives while blocking path traversal. Legacy Maven-coordinate fallback and more complete OS/feature rule matching are also included. Android downloads are stored in app-private files. The landscape dashboard's INSTALL button now invokes the installer and displays current-file byte progress, completion location, and errors. Desktop Java runtime detection and per-platform default game directories are included; Android currently reports that a Java runtime is not yet available. A validated process-launch pipeline is now implemented for desktop: it prepares classpath/JVM/game arguments, checks Java major-version compatibility, requires a non-empty official account session, applies configurable minimum/maximum heap values, launches the Java process, and captures output in latest.log. Android explicitly reports that game process launching is not available. A post-install verifier can recheck expected file sizes and SHA-1 hashes. Automatic Java runtime downloading/installation, Microsoft account sign-in, Fabric/Forge installation, and Android game process launching are not implemented yet, and the launch control remains locked until official Microsoft authentication is configured. Android internet permission is declared.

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
Mojang manifest/metadata retrieval, a platform-aware install-plan model, launch-argument parsing, launch-configuration preparation, platform download APIs, SHA-1/size verification, native archive extraction, an installation progress UI, desktop Java runtime detection, a desktop process-launch pipeline, launch preflight checks, installed-file verification, a dashboard verification action, and configurable heap-memory controls have been implemented in source. Build and runtime testing have not yet been run.
