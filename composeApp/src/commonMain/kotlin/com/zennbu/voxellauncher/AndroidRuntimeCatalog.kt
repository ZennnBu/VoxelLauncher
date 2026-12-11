package com.zennbu.voxellauncher

/**
 * Verified ARM64 Android JRE artifacts published by AngelAuraMC's
 * OpenJDK build project. Sizes and SHA-256 values are from the GitHub
 * Releases API; the archive is upstream-built, not an official Mojang runtime.
 */
fun verifiedAndroidArm64RuntimeCatalog(): List<AndroidRuntimePackage> = listOf(
    AndroidRuntimePackage(
        javaMajor = 17,
        architecture = "aarch64",
        archiveUrl = "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download/download_jre17/jre17-android-arm64.tar.xz",
        archiveSha256 = "e162c860fe05ee4a4e4af7606437419879f6c748386a7b09fa77d10db6a64091",
        archiveSizeBytes = 26_900_804L,
        archiveRoot = "",
        archiveFormat = "tar.xz"
    ),
    AndroidRuntimePackage(
        javaMajor = 21,
        architecture = "aarch64",
        archiveUrl = "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download/download_jre21/jre21-android-arm64.tar.xz",
        archiveSha256 = "8d41ec401ee59f7722df60ed991f81ad146e130452804bfdd8a05d3436f7bbfe",
        archiveSizeBytes = 28_675_516L,
        archiveRoot = "",
        archiveFormat = "tar.xz"
    ),
    AndroidRuntimePackage(
        javaMajor = 25,
        architecture = "aarch64",
        archiveUrl = "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download/download_jre25/jre25-android-arm64.tar.xz",
        archiveSha256 = "d3eb7afe2240c26728a1bb440502c5f18ac3883e932d202dd7f0c9bcbbce4c37",
        archiveSizeBytes = 38_031_580L,
        archiveRoot = "",
        archiveFormat = "tar.xz"
    )
)
