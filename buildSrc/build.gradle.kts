plugins {
    `kotlin-dsl`
}

repositories {
    gradlePluginPortal()
    maven {
        name = "Fabric"
        url = uri("https://maven.fabricmc.net/")
    }
    maven {
        name = "legacy-fabric"
        url = uri("https://repo.legacyfabric.net/repository/legacyfabric/")
    }
    mavenCentral()
}

val kotlinVersion: String by project
val loomVersion: String by project
val modPublishVersion: String by project


dependencies {
    api(libs.loom)
    api(libs.legacy.looming)
    api(libs.publish)
    api(libs.maven)
    api(libs.fmg)
    // The PvZ mod toolchain (`:pvzp`). 1.0.16 is on the Gradle Plugin Portal; `repositories` above
    // resolves the plugin marker from it, the same way a mod build resolves the plugin by id.
    api(libs.pvz.loom)
}