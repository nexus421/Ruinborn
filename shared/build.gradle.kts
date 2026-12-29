import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Shared game rules, DTOs and balance data classes (Kotlin Multiplatform).
// Everything lives in commonMain. For now there is only the JVM target (server, desktop, Android).
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain {
        languageVersion = JavaLanguageVersion.of(25)
        vendor = JvmVendorSpec.AMAZON
    }
    jvm {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_17
            freeCompilerArgs.add("-Xjdk-release=17")
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(layout.buildDirectory.dir("generated/balance"))
            kotlin.srcDir(layout.buildDirectory.dir("generated/world"))
            dependencies {
                api(libs.serialization.json)
            }
        }
        commonTest {
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}

tasks.withType<JavaCompile>().configureEach { options.release = 17 }

// Data files that every module needs are embedded as constants, so tests, server, app and simulation use the same values without
// platform-specific resource loading: the default balance as the single source of all game numbers (own values of a server are merged
// over it), and the tiles of the map that `:tools:paintScenery` writes together with its pictures.
fun embed(task: String, file: String, folder: String, name: String, constant: String) = tasks.register(task) {
    val input = layout.projectDirectory.file(file)
    val output = layout.buildDirectory.dir("generated/$folder")
    inputs.file(input)
    outputs.dir(output)
    doLast {
        val escaped = buildString {
            input.asFile.readText(Charsets.UTF_8).forEach { c ->
                when (c) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '$' -> append("\\$")
                    '\n' -> append("\\n")
                    '\r' -> {}
                    else -> append(c)
                }
            }
        }
        val target = output.get().file("bayern/kickner/ruinborn/shared/$folder/$name.kt").asFile
        target.parentFile.mkdirs()
        target.writeText(
            """
            |// GENERATED from shared/$file. Do not edit by hand.
            |package bayern.kickner.ruinborn.shared.$folder
            |
            |object $name {
            |    const val $constant: String = "$escaped"
            |}
            |""".trimMargin()
        )
    }
}

val generateDefaultBalance = embed("generateDefaultBalance", "balance/balance.json", "balance", "DefaultBalance", "JSON")
val generateDefaultTiles = embed("generateDefaultTiles", "world/tiles.txt", "world", "DefaultTiles", "TEXT")

tasks.matching { it.name.startsWith("compileKotlin") || it.name.endsWith("SourcesJar") }.configureEach {
    dependsOn(generateDefaultBalance, generateDefaultTiles)
}
