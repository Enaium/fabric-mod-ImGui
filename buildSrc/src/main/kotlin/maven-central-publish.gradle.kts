import com.vanniktech.maven.publish.JavaLibrary
import com.vanniktech.maven.publish.JavadocJar

/**
 * Maven Central publication of this repository's library artifacts.
 *
 * <p>The game modules publish as `fabric-gui-imgui` with the target classifier (`mc` for the
 * Minecraft modules, `pvzp` for the PvZ-Portable module); the shared API publishes as
 * `fabric-gui-imgui-api` without a classifier.
 */
plugins {
    // The `base` variant only installs the `mavenPublishing` extension; the publication is set up
    // below, where this script knows whether the project already has one (see the PvZ toolchain).
    id("com.vanniktech.maven.publish.base")
}

afterEvaluate {
    // The modules apply this script before they set their version (the Minecraft modules get theirs
    // from the multi-game build), hence the deferred read.
    val isPvz = project.path == ":pvzp"
    val isApi = project.path == ":api"
    val artifactId = if (isApi) "${rootProject.name}-api" else rootProject.name
    val targetClassifier = when {
        isPvz -> "pvzp"
        else -> "mc"
    }

    mavenPublishing {
        if (isPvz) {
            // The PvZ toolchain registers the `maven` publication itself (from `components.java`).
            // Reuse it and add the source/javadoc artifacts Maven Central requires; creating another
            // publication would clash with it on the fixed publication name. The jars are picked up
            // by the publication because it publishes the `java` component.
            extensions.configure(JavaPluginExtension::class.java) {
                withSourcesJar()
                withJavadocJar()
            }
        } else {
            configure(JavaLibrary(JavadocJar.Javadoc(), sourcesJar = true))
        }

        publishToMavenCentral(automaticRelease = true)

        signAllPublications()

        coordinates(
            groupId = rootProject.group.toString(),
            artifactId = artifactId,
            version = project.version.toString()
        )

        pom {
            name = if (isApi) "Fabric Gui ImGui API" else "Fabric Gui ImGui"
            description = if (isApi) "Fabric Gui ImGui API" else "Fabric Gui Library"
            url = "https://github.com/Enaium/fabric-mod-ImGui"
            licenses {
                license {
                    name = "The Apache License, Version 2.0"
                    url = "http://www.apache.org/licenses/LICENSE-2.0.txt"
                }
            }
            developers {
                developer {
                    name = "Enaium"
                    url = "https://github.com/Enaium"
                }
            }
            scm {
                connection.set("scm:git:git://github.com/Enaium/fabric-mod-ImGui.git")
                developerConnection.set("scm:git:ssh://github.com/Enaium/fabric-mod-ImGui.git")
                url.set("https://github.com/Enaium/fabric-mod-ImGui")
            }
        }
    }
    if (!isApi) {
        val disableObfuscation = findProperty("fabric.loom.disableObfuscation")?.toString()?.toBoolean() ?: false
        val jarTask = if (isPvz || disableObfuscation) "jar" else "remapJar"
        // The Java component publishes its main jar without a classifier, while this library is
        // addressed by the target classifier. Move the classifier onto the component itself: the
        // publication then carries one jar at that classifier and the module metadata points to it,
        // instead of publishing an unclassified copy next to the classified artifact.
        val artifactTask = tasks.named(jarTask)
        listOf("apiElements", "runtimeElements").forEach { configurationName ->
            configurations.named(configurationName) {
                outgoing.artifacts.clear()
                outgoing.artifact(artifactTask) {
                    classifier = targetClassifier
                }
            }
        }
    }
}
