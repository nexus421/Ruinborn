import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Build tools: texture packing (gdx-tools) and bitmap fonts (FreeType, only here).
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain {
        languageVersion = JavaLanguageVersion.of(25)
        vendor = JvmVendorSpec.AMAZON
    }
    compilerOptions { jvmTarget = JvmTarget.JVM_25 }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.gdx)
    implementation(libs.gdx.tools)
    implementation(libs.gdx.backend.headless)
    implementation(variantOf(libs.gdx.platform) { classifier("natives-desktop") })
    implementation(libs.gdx.freetype)
    implementation(variantOf(libs.gdx.freetype.platform) { classifier("natives-desktop") })

    testImplementation(kotlin("test"))
}

// The tests read the pictures and the layout like the tasks below do.
tasks.test { workingDir = rootProject.projectDir }

tasks.register<JavaExec>("packTextures") {
    group = "ruinborn"
    description = "Packt assets-raw/sprites mit dem libGDX-TexturePacker nach assets/atlas/ (world, people, horde und ui). Nach den anderen ausführen."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "bayern.kickner.ruinborn.tools.PackTexturesKt"
    workingDir = rootProject.projectDir
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

tasks.register<JavaExec>("paintScenery") {
    group = "ruinborn"
    description = "Malt Boden, Mauern und Kleinkram der Basis und die Weltkarte nach assets/."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "bayern.kickner.ruinborn.tools.scenery.PaintSceneryKt"
    workingDir = rootProject.projectDir
    jvmArgs("--enable-native-access=ALL-UNNAMED", "-Djava.awt.headless=true", "-Xmx6g")
}

tasks.register<JavaExec>("generateFonts") {
    group = "ruinborn"
    description = "Erzeugt die Bitmap-Schriften (Noto Sans 16/20/28 px, in doppelter Größe) nach assets/fonts/ und assets-raw/fonts/. Danach packTextures ausführen."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "bayern.kickner.ruinborn.tools.GenerateFontsKt"
    workingDir = rootProject.projectDir
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}
