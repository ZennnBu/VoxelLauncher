# VoxelLauncher

An original, landscape-first launcher for **Minecraft: Java Edition**.

## Targets
- Android
- Windows, Linux, and macOS desktop

## Product scope
- Fetch the official Mojang Minecraft Java version manifest
- Select release, snapshot, and other manifest-listed versions
- Vanilla launch foundation
- Fabric profile installation and Forge installer execution/profile merging foundations (cross-version verification pending)
- Desktop Java runtime detection plus checksum-verified Temurin JRE download, extraction and registration; Android Java runtime remains unavailable
- Dedicated Versions browser with search and release/snapshot filters
- Dedicated Settings page for memory and renderer preferences
- Separate Mods, Modpacks, and Resource Packs sections powered by Modrinth search/version APIs
- Installed-content manager for local mods and resource packs, with enable/disable and confirmed removal actions
- Modrinth mod and resource-pack file installation into standard game folders
- Modrinth modpack `.mrpack` import into isolated profile folders, including indexed dependency downloads, SHA-512 verification, and overrides
- Configurable minimum and maximum heap memory controls, persisted between sessions and applied to prepared JVM launch arguments
- Persisted renderer preference (selection only; native renderer integration remains pending)
- Original matte-black and metallic-gold landscape dashboard
- Android graphics backend selection design: Auto, Holy GL4ES, LTW, Freedreno, Zink, and Turnip

No Bedrock edition and no unrelated entertainment or social features.

## Version manifest
The app requests Mojang's public version manifest over HTTPS and displays version IDs and manifest types. When a version is selected, it reads Java requirements, client artifact metadata, OS/architecture-filtered libraries, native classifiers, asset-index metadata, and asset object hashes/URLs/sizes. Platform detection is implemented for Android and desktop OSes. Mojang JVM/game argument templates (modern and legacy metadata formats) are parsed, and a platform-neutral launch-preparation helper resolves standard placeholders when supplied with a valid account session and installed paths. A platform-specific download engine now streams client, library, asset-index, and asset-object files into the launcher directory, reports byte progress, checks expected file sizes and SHA-1 hashes when provided, and safely extracts native ZIP archives while blocking path traversal. Legacy Maven-coordinate fallback and more complete OS/feature rule matching are also included. Android downloads are stored in app-private files. The landscape dashboard's INSTALL button now invokes the installer and displays current-file byte progress, completion location, and errors. Desktop Java runtime detection and per-platform default game directories are included; Android currently reports that a Java runtime is not yet available. A desktop process-launch pipeline prepares classpath/JVM/game arguments, checks Java major-version compatibility, requires a verified official account session, applies configured heap values, launches the Java process, and captures output in latest.log. Android explicitly reports that game process launching is not available. A post-install verifier can recheck expected file sizes and SHA-1 hashes. Microsoft device-code OAuth request and polling foundations are implemented using Microsoft's official consumer endpoints; the developer must configure a Microsoft Entra application Client ID. This returns only a Microsoft OAuth token and does not yet complete Xbox Live, XSTS, Minecraft Services login, Minecraft ownership checks, or a launch-ready Minecraft session. Fabric profile/library installation and Forge installer execution/profile merging are implemented as source foundations; broad version compatibility and actual game launch still require testing. Adoptium Temurin JRE release metadata lookup is implemented for supported desktop OS/architectures; downloading, safe extraction, runtime registration, and Android-compatible Java runtime support are not implemented. Android game process launching is not implemented, and the launch control remains locked until the complete official account and runtime pipeline is available. Android internet permission is declared.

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
Mojang manifest/metadata retrieval, a platform-aware install-plan model, launch-argument parsing, launch-configuration preparation, platform download APIs, SHA-1/size verification, native archive extraction, an installation progress UI, desktop Java runtime detection, a desktop process-launch pipeline, launch preflight checks, installed-file verification, a dashboard verification action, configurable heap-memory controls, Microsoft device-code OAuth request/polling foundations, Fabric loader/profile metadata lookup, Forge promotion lookup, and Adoptium Temurin runtime catalog lookup have been implemented in source. These authentication and loader/runtime additions are metadata foundations only, not completed sign-in or installation flows. Modrinth search, game-version/loader filtering, project version browsing, and direct mod/resource-pack file downloads are implemented in separate navigation sections. Modpack `.mrpack` import now parses the Modrinth index, creates an isolated profile directory, downloads client-supported indexed files, verifies SHA-512 hashes when supplied, and applies overrides. A Profiles navigation page lists imported instances, shows Minecraft/loader/file metadata, persists the selected active profile, and supports profile rename and removal. Authenticated desktop launch now consumes the active profile directory and merges installed Fabric/Forge metadata; real-world loader compatibility still requires testing. The Profiles section lists imported Modrinth instances, persists active selection, supports rename/delete, and stores profile metadata; active profile directories are selected by the desktop launch pipeline. The Installed section lists local mod JARs and resource-pack ZIPs, can disable or re-enable them by changing their extension, and supports confirmed permanent removal. The Versions navigation page now browses the Mojang manifest with text search and release/snapshot filters; Settings has its own navigation destination. Build and runtime testing have not yet been run. Build and runtime testing have not yet been run.


### Modpack import reliability
- Imports are staged separately and only renamed into the final profile after all work succeeds.
- Client overrides are applied after regular overrides; client-unsupported files are skipped.
- Supplied SHA-512 and SHA-1 hashes are both checked when available; files require a supported hash, size, and HTTPS download URL.
- Failed imports clean their staging directory. Existing profile names are not overwritten.


### Modpack profile manager
- Each imported Modrinth project version receives its own profile ID to avoid collisions between different releases.
- Successful imports write a local `.voxel-profile.json` manifest containing the profile name, Minecraft version, loader dependencies, source format, and installed-file count.
- The Profiles page discovers registered profile folders and displays their metadata.
- Active profile selection is persisted in `profiles/active-profile.txt`.
- Profiles can be renamed (including updating the active-profile pointer) or deleted; deleting the active profile clears the pointer.
- Android and desktop platform file APIs provide directory listing and safe text metadata writes.
- Profile selection is currently management-only; it is not yet used by the Minecraft launch pipeline.


### Profile manager reliability

The imported Modrinth profile manager now:
- Sorts profiles alphabetically by display name.
- Validates profile IDs and metadata before showing a profile.
- Ignores incomplete/staging folders rather than treating them as usable profiles.
- Checks the saved active-profile pointer and clears stale selections.
- Restricts renamed profile IDs to 1–64 safe characters.
- Prevents rename collisions and updates profile metadata after a rename.
- Keeps the active-profile pointer synchronized when the active profile is renamed or deleted.
- Requires an explicit confirmation step before deleting a profile and its contents.

Profile selection is still local management state; it does not yet switch the Minecraft launch directory or install the pack's Fabric/Forge loader.


### Loader compatibility and profile isolation
- Imported profiles now receive separate `mods`, `resourcepacks`, `saves`, `config`, and `screenshots` folders inside their own profile directory.
- The profile manifest records the game directory and the profile-specific content folders.
- The Profiles page can check each declared Fabric/Forge dependency against official Fabric loader metadata or Forge recommended/latest promotions.
- Fabric loader metadata can be resolved to its official profile JSON and summarized into main-class and library-coordinate data for a future installer.
- Forge recommended/latest versions can be resolved to their official Maven installer artifact URL and coordinate.
- These are compatibility and artifact-resolution foundations only. They do not yet download/run installers, create launch profiles, or switch the actual game launch directory.


### Recent account and loader foundations
- Microsoft OAuth now supports refresh-token exchange.
- Xbox Live authentication and XSTS token exchange are implemented using the official service endpoints.
- Minecraft Services login now verifies the Java entitlement and retrieves the authenticated Java profile before returning a launch session.
- Imported Fabric profiles can download the official Fabric profile JSON and its declared Maven libraries into the profile.
- Imported Forge profiles can download the officially promoted installer JAR into a profile-local folder. The installer is not executed automatically.
- Profile manifests record loader installation status and details, and loader compatibility can be re-verified and saved.
- The Profiles screen exposes Fabric installation, Forge installer download, and loader re-verification actions.
- Main Minecraft download progress callbacks are dispatched back through the Compose coroutine scope before updating UI state.

### Still not complete
- Microsoft tokens are not yet stored in Android Keystore / a desktop OS credential vault; do not persist refresh tokens in plain preferences.
- Active-profile desktop launch and authenticated PLAY are wired; Android runtime/native support and comprehensive integration tests remain.
- Fabric profile metadata and libraries are merged into launch preparation; validate actual launches across supported Minecraft versions.
- Forge installer execution and generated-version metadata merging are implemented on desktop; native/library compatibility needs real-world verification.
- Android Java runtime installation, desktop Java runtime download/extraction/registration, Android-compatible native libraries, and real renderer backend integration remain pending.
- The renderer selector remains a preference only. RAM values are included in launch argument preparation, but end-to-end process-launch verification remains pending.
- Build and runtime testing have not been run.


### Secure accounts, managed Java and profile launch foundations
- Refresh tokens can be stored through platform secure-storage APIs: Android Keystore AES-GCM encrypted preferences, macOS Keychain, Linux Secret Service (secret-tool), and Windows DPAPI-protected per-user files.
- completeMicrosoftSignInAndStore performs the Xbox/XSTS/Minecraft Java entitlement/profile exchange before saving the rotating Microsoft refresh token. refreshStoredMinecraftSession refreshes and re-verifies the Minecraft session.
- Desktop users can install a Temurin JRE from Settings. The downloaded archive is checksum-verified before extraction and the executable path is registered for subsequent runtime detection.
- Fabric launch metadata can be merged from the installed official profile, including its main class, arguments and downloaded libraries.
- Forge installer execution is available on desktop after downloading the official installer. The generated Forge version profile is parsed and merged into launch metadata.
- The process launcher validates the Java runtime, authenticated account fields, unresolved placeholders, classpath and configured RAM before starting a desktop process. The dashboard verifies install files before launch and displays errors; launch output is written to the game directory log.
- The selected modpack profile's directory is used as the game working directory; installed mods and resource packs are managed inside the selected profile.
- Android installation planning now skips desktop Linux native archives instead of downloading incompatible binaries.

### Explicit platform limitations still remaining
- Microsoft sign-in UI and the OAuth Client ID still need to be configured and connected to the dashboard; secure storage and verified-session APIs are foundations, not a finished account screen.
- Forge installer output and profile merging need real-world verification against multiple Forge versions before claiming broad compatibility.
- Android cannot run the downloaded desktop Temurin JRE. A compatible Android Java runtime/ART integration and Android-native Minecraft libraries are still required; Minecraft process launch remains disabled on Android.
- Renderer choices remain preferences only. GL4ES/LTW/Zink/Turnip/Freedreno require platform-specific native binaries, GPU/driver checks and runtime integration.
- Imported Modrinth profiles still require a base Minecraft version installation in the shared game directory before they can launch.
- No build, compilation, emulator test or desktop runtime test has been run for these recent changes.

### Microsoft account UI and desktop launch wiring
- The Account page accepts the developer's Microsoft OAuth public Client ID and persists it with ordinary launcher preferences; OAuth refresh tokens remain in platform credential storage only.
- Sign-in uses Microsoft's official device-code flow, displays the one-time verification code, polls for approval, exchanges the token through Xbox Live/XSTS/Minecraft Services, and checks Minecraft Java ownership/profile before enabling the account.
- The account page can restore a saved session by rotating the Microsoft refresh token, and sign out removes the stored credential.
- The dashboard PLAY control now calls the desktop process-launch pipeline only when the user has a verified account, a compatible Java runtime, current install metadata and a completed installation. It re-verifies required game files immediately before launch and reports launch errors.
- A modpack declaring Fabric or Forge cannot silently launch as Vanilla while its loader installation is still pending.
- Android Java game launching remains unavailable. The Microsoft OAuth Client ID must be supplied by the launcher developer; no client secret is embedded.
- The PLAY/authentication integration has not been compiled or runtime-tested in this repository yet.

### Profile base-game installation and Java version matching
- Imported Modrinth profiles record whether their required base Minecraft version has been installed in the shared Mojang game directory.
- The Profiles screen now has an **INSTALL BASE GAME** action per profile. It resolves the exact Minecraft version from Mojang's official manifest, creates the platform-specific install plan, downloads client/libraries/assets, displays per-file progress, and records the completed base-game installation in the profile manifest.
- Base-game files are shared in the launcher's standard versions/libraries/assets directories; profile-specific mods, resource packs, saves and configuration remain isolated in the profile game directory.
- Settings now reads the required Java major version from the selected Minecraft version metadata and installs that matching Temurin runtime instead of always installing Java 21. Java 21 remains the fallback only while version metadata is unavailable.
- This feature set has not been compiled or device-tested yet. Android game execution and Android-compatible native/runtime integration remain unavailable.

### Follow-up batch: automatic profile and runtime setup
- The launcher now reads the active profile's Minecraft version when the dashboard first loads and selects that exact Mojang version automatically (falling back to the latest release when no active profile/version is available).
- Java installation now follows the selected Minecraft version's required major version instead of always choosing Java 21. The Settings panel reports the detected requirement.
- After a managed Java installation completes, the dashboard refreshes Java runtime detection so PLAY does not remain stuck with a stale pre-install runtime snapshot.
- Each imported Modrinth profile now tracks base-game installation state. Profiles can install or repair their exact Minecraft base version from Mojang's official manifest, with per-file progress and post-download verification.
- If the shared base-game version already exists and passes verification, profile setup reuses it rather than downloading the same client, libraries and assets again.
- The shared base-game files remain in the standard launcher directories; profile-specific mods, resource packs, saves and configuration remain in the profile's own game directory.
- These changes are source-level implementation only; compilation and real launch tests have not been run.


## Device compatibility diagnostics

The Settings panel now reads live platform diagnostics instead of guessing device support:
- Android manufacturer/model, OS release and API level.
- Supported Android ABIs and the launcher's normalized primary architecture.
- Total and currently available system RAM.
- Available storage for the launcher app's private files directory.
- The exact app-private game-data directory used by the launcher.
- An explicit Android Java-launch status; Android game launching remains unavailable until a compatible Java runtime and native integration are implemented.
- An explicit graphics status; renderer choices remain preferences only until their native backends are integrated.

Desktop also reports its OS, architecture, JVM memory and available filesystem space through the same cross-platform diagnostics contract. These are informational checks, not a claim that Android Java launching or GL/Vulkan renderer integration is complete.


## Android runtime staging and Forge validation groundwork

- Added inspection of an Android JVM runtime directory under the app-private `runtimes/<major>/` layout. A candidate must contain `bin/java`, `lib/server/libjvm.so`, and a `release` metadata file.
- Android runtime detection now reports staged runtime metadata but deliberately keeps `available=false` until Android linker compatibility and JVM startup are proven. It does not execute downloaded binaries or accept a desktop JRE as Android-ready.
- Added exact Forge Maven installer artifact validation for a requested Minecraft/Forge version, beyond relying only on recommended/latest promotion aliases.
- These are runtime/compatibility groundwork, not completed Android Java installation, native bridge, renderer drivers, or Forge installer execution on Android.


## Android runtime and native execution groundwork (latest)

- Added a catalog package model that accepts only HTTPS ARM64 Android runtime packages with an independently supplied SHA-256 digest, exact archive size and matching required Java major.
- Added an Android installer that downloads to a temporary file, checks redirect protocol, byte count and SHA-256, extracts into a staging directory with path traversal and expanded-size limits, validates Java release metadata, and publishes the runtime without discarding the previous version on failure.
- Runtime layout detection recognizes common server-JVM library locations. The installer does not claim that a runtime is ready merely because its files exist.
- Added an on-device `java -version` smoke-test function. A successful probe is required before runtime startup can be considered validated; Minecraft launch still additionally requires verified LWJGL/native libraries and renderer support.
- Added Android native dependency/ABI assessment, a gated process-launch request and a process bridge restricted to launcher-managed runtime and game directories.
- Added renderer package manifest validation for ABI, API level, HTTPS source, SHA-256 and license attribution. No GL4ES, LTW, Zink, Turnip or Freedreno binary is included by this change.
- Added conservative Forge Android compatibility assessment. Forge remains blocked until Android installer execution and a compatible Android JVM are actually validated.
- **Not yet complete:** no Android JVM distribution is bundled or configured in a live catalog; no LWJGL Android bridge or graphics driver binaries are packaged; PLAY is not connected to the Android process bridge; no physical-device test has been completed.


## Android Runtime Manager (new)

- Added a pinned ARM64 Android OpenJDK catalog for Java 17, 21 and 25. The archive URLs, exact byte sizes and SHA-256 digests are taken from the upstream AngelAuraMC OpenJDK build project's GitHub Releases API. This is a community-built Android runtime distribution, not a Mojang or Microsoft runtime.
- Added TAR.XZ extraction with path containment checks, bounded expanded size, symlink validation, staged publication and rollback protection. Downloads can be cancelled; cancellation removes temporary archive/staging data. Failed downloads can be retried from the Runtime Manager.
- Added a horizontal-launcher Runtime Manager screen with Java-version selection, download progress, cancel/retry and an automatic `java -version` smoke test after installation.
- Added Android JVM argument preparation for memory limits, native library path, game home and temporary directory.
- Added a native-library hash/load probe and tightened compatibility checks so Android GLFW and OpenAL are required in addition to the JVM and LWJGL bridge.
- Renderer options other than Auto are locked until their actual native packages are installed and verified.

**Still blocked / not complete:** the upstream runtime packages are catalogued and installable in source, but the runtime manager has not yet passed CI or a physical-device install test. No compatible LWJGL/GLFW or OpenAL native binaries are packaged, no GLFW surface/input bridge is implemented, no audio playback test has passed, and no third-party graphics backend is integrated. Android Minecraft PLAY remains disabled.


## Native window, audio and renderer groundwork

- Added an Android `SurfaceView` host that exposes surface create/change/destroy lifecycle events and forwards touch/key input for a future Android GLFW bridge.
- Added an OpenAL shared-library loader probe that only loads libraries from launcher-private storage and reports missing/failed libraries.
- Added a renderer backend registry. A backend is considered selectable only when its manifest exists and every declared native library is loaded with no failures.
- These are bridge/probe layers only. No Android GLFW JNI implementation, LWJGL Android native build, OpenAL Android binaries, renderer driver binaries, or real game/audio rendering test is bundled yet.
