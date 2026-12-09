import org.gradle.api.tasks.SourceSetContainer
import org.gradle.jvm.tasks.Jar

plugins {
    java
    `java-library`
    id("maven-central-publish")
}

// The API artifact is the shared core published on its own: it has no sources of its own, the
// classes and sources are the core's, the same classes every game module merges into its jar.
val mcVersion = rootProject.version.toString()
version = "$mcVersion+imgui.${libs.versions.imgui.get()}"

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

dependencies {
    // The core API exposes ImGui types; the natives are only needed at runtime.
    api(libs.imgui.java.binding)
    runtimeOnly(libs.imgui.java.natives.windows)
    runtimeOnly(libs.imgui.java.natives.linux)
    runtimeOnly(libs.imgui.java.natives.macos)
}

gradle.projectsEvaluated {
    val core = project(":core").extensions.getByType(SourceSetContainer::class.java).getByName("main")
    tasks.jar {
        from(core.output.classesDirs)
    }
    tasks.named<Jar>("sourcesJar") {
        from(core.java.srcDirs)
    }
}
