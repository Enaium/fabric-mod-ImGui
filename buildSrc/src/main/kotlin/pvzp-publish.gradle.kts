import me.modmuss50.mpp.PublishModTask

/**
 * Publishing of a PvZ-Portable module as a GitHub release.
 *
 * <p>GitHub is the only mod release channel for PvZ modules; Maven Central is configured separately
 * by `maven-central-publish`. CurseForge and Modrinth are not used.
 */
plugins {
    id("me.modmuss50.mod-publish-plugin")
}

afterEvaluate {
    val jarTask = tasks.named<AbstractArchiveTask>("jar")
    // The mod release file is the full artifact name with the classifier at the end, matching the
    // Maven Central artifact: fabric-gui-imgui-<version>-pvzp.jar. The aggregate task and every
    // platform task must see it, since the platforms inherit the file when they are created.
    val modPublishTasks = setOf("publishMods", "publishGithub")
    if (gradle.startParameter.taskNames.any { it.split(":").any { part -> part in modPublishTasks } }) {
        jarTask.configure {
            archiveBaseName.set(rootProject.name)
            archiveClassifier.set("pvzp")
        }
    }

    publishMods {
        file = jarTask.get().archiveFile.get()
        type = STABLE
        displayName = "fabric-gui-imgui-pvzp ${project.version}"
        changelog = rootProject.file("pvzp/changelog.md").readText(Charsets.UTF_8)
        modLoaders.add("fabric")

        github {
            repository = "Enaium/fabric-mod-ImGui"
            accessToken = providers.gradleProperty("github.token")
            commitish = "master"
            tagName.set("${project.version}-pvzp")
        }

        tasks.withType<PublishModTask>().configureEach {
            dependsOn(jarTask)
        }
    }
}
