import me.modmuss50.mpp.PublishModTask

/**
 * Publishing of a PvZ-Portable module: the built jar as a GitHub release.
 *
 * <p>PvZ modules are not on CurseForge, Modrinth or Maven Central - their distribution is the
 * repository's releases - so this plugin configures that one channel, and only that one.
 */
plugins {
    id("me.modmuss50.mod-publish-plugin")
}

afterEvaluate {
    publishMods {
        file = tasks.named<AbstractArchiveTask>("jar").get().archiveFile.get()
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
            dependsOn(tasks.named("jar"))
        }
    }
}
