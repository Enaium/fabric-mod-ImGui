import me.modmuss50.mpp.PublishModTask
import org.gradle.util.internal.VersionNumber

plugins {
    java
    id("me.modmuss50.mod-publish-plugin")
    // Maven Central is a separate concern and a separate script; every Minecraft module is
    // published there as well as on the mod platforms.
    id("maven-central-publish")
}

afterEvaluate {

    val disableObfuscation = properties.getOrDefault("fabric.loom.disableObfuscation", false).toString().toBoolean()
    val jarTask = tasks.named<AbstractArchiveTask>(if (disableObfuscation) "jar" else "remapJar")
    // The mod release file carries the same classifier as the Maven artifact. The aggregate task and
    // every platform task must see it, since the platforms inherit the file when they are created.
    val modPublishTasks = setOf("publishMods", "publishCurseforge", "publishModrinth", "publishGithub")
    if (gradle.startParameter.taskNames.any { it.split(":").any { part -> part in modPublishTasks } }) {
        jarTask.configure { archiveClassifier.set("mc") }
    }

    publishMods {
        val minecraftVersion = properties["minecraft.version"].toString()
        val modern = VersionNumber.parse(minecraftVersion) >= VersionNumber.parse("1.14")
        file = jarTask.get().archiveFile.get()
        type = STABLE
        displayName = "fabric-gui-imgui ${project.version}"
        changelog = rootProject.file("mc/changelog.md").readText(Charsets.UTF_8)
        // Modrinth rejects `fabric` for versions before 18w43b; the legacy line uses the
        // `legacy-fabric` loader instead.
        modLoaders.add(if (modern) "fabric" else "legacy-fabric")

        curseforge {
            projectId = "1423038"
            accessToken = providers.gradleProperty("curseforge.token")
            minecraftVersions.add(property("minecraft.version").toString())
            // CurseForge requires at least one version of the environment group.
            // The mod only renders ImGui on the client, so it is client-only.
            clientRequired = true
            serverRequired = false
        }

        modrinth {
            projectId = "M78HuV3L"
            accessToken = providers.gradleProperty("modrinth.token")
            minecraftVersions.add(property("minecraft.version").toString())
            if (!modern) {
                requires("moehreag-legacy-lwjgl3")
            }
        }

        github {
            repository = "Enaium/fabric-mod-ImGui"
            accessToken = providers.gradleProperty("github.token")
            commitish = "master"
            tagName.set("${project.version}-mc")
        }

        tasks.withType<PublishModTask>().configureEach {
            dependsOn(jarTask)
        }
    }
}