plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ktor) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.compose.multiplatform) apply false
}

allprojects {
    group = "bayern.kickner.ruinborn"
    version = providers.gradleProperty("ruinborn.versionName").get()
}

// versionCode = MAJOR * 10000 + MINOR * 100 + PATCH from ruinborn.versionName (concept section 16, E-31).
// Android, the desktop client and the server all use this one value, so it can never be forgotten.
val ruinbornVersionCode: Int = run {
    val name = providers.gradleProperty("ruinborn.versionName").get()
    val parts = Regex("""^(\d+)\.(\d+)\.(\d+)$""").matchEntire(name)?.groupValues?.drop(1)?.map { it.toInt() }
        ?: throw GradleException("ruinborn.versionName must be MAJOR.MINOR.PATCH, got '$name'")
    val (major, minor, patch) = parts
    if (minor > 99 || patch > 99) throw GradleException("ruinborn.versionName '$name': MINOR and PATCH must be at most 99")
    major * 10000 + minor * 100 + patch
}
extra["ruinbornVersionCode"] = ruinbornVersionCode

subprojects {
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}
