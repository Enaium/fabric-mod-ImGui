import java.util.Properties

plugins {
    java
    `java-library`
}

// The core is game independent: its compiled classes and resources are the shared output every
// platform module (mc and pvzp) merges into its own jar. It is never published as an artifact of its
// own - there is nothing to resolve it as a dependency, by design.
val mcVersion = Properties().apply {
    rootProject.file("mc/gradle.properties").inputStream().use { load(it) }
}.getProperty("version")

version = "$mcVersion+imgui.${libs.versions.imgui.get()}"

dependencies {
    // `api`, not `implementation`: a platform module (and `pvzp`) implements ImGuiService against
    // this binding, so the binding is part of what depending on `core` compiles against.
    api(libs.imgui.java.binding)
    implementation(libs.imgui.java.natives.windows)
    implementation(libs.imgui.java.natives.linux)
    implementation(libs.imgui.java.natives.macos)

    testImplementation(platform("org.junit:junit-bom:5.10.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}