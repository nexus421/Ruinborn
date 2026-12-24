import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Packages the desktop client (:lwjgl3) per OS with a bundled Java runtime (E-32). The Compose Multiplatform
// Gradle plugin only does the packaging here (jpackage/jlink, WiX on Windows). It requires the Compose compiler
// plugin, which in turn requires the Compose runtime as soon as it compiles code. This module has no sources, so
// nothing is compiled and no Compose library ends up in the app.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain {
        languageVersion = JavaLanguageVersion.of(25)
        vendor = JvmVendorSpec.AMAZON
    }
}

dependencies {
    implementation(project(":lwjgl3"))
}

val versionName = providers.gradleProperty("ruinborn.versionName").get()
val versionCode = rootProject.extra["ruinbornVersionCode"] as Int

compose.desktop {
    application {
        mainClass = "bayern.kickner.ruinborn.lwjgl3.Lwjgl3LauncherKt"
        jvmArgs += "--enable-native-access=ALL-UNNAMED"
        // LWJGL3 must run on the first thread on macOS. Packaging runs on the target OS, so this check is enough.
        if (System.getProperty("os.name").startsWith("Mac")) jvmArgs += "-XstartOnFirstThread"
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "Ruinborn"
            packageVersion = versionName
            description = "Ruinborn"
            vendor = "Marvin Kickner"
            licenseFile.set(rootProject.file("LICENSE"))
            // The plugin's default module set covers the app (checked: login over HTTPS, WebSocket, map, dialogs;
            // suggestModules adds nothing). jdk.unsupported is cheap insurance for libraries that probe sun.misc.Unsafe.
            modules("jdk.unsupported")
            linux {
                iconFile.set(file("icons/ruinborn.png"))
                shortcut = true
                menuGroup = "Game"
                appCategory = "games"
            }
            windows {
                iconFile.set(file("icons/ruinborn.ico"))
                // Never change: a newer MSI with the same ID replaces the installed version.
                upgradeUuid = "a7e096a2-393c-4608-93e6-81b22a28c0ea"
                perUserInstall = true
                shortcut = true
                menuGroup = "Ruinborn"
            }
            macOS {
                iconFile.set(file("icons/ruinborn.icns"))
                bundleID = "bayern.kickner.ruinborn"
                // jpackage refuses macOS versions that start with 0 (0.1.0). The versionCode is never 0 and always grows.
                packageVersion = versionCode.toString()
            }
        }
    }
}
