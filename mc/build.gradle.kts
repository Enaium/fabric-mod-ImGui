import org.gradle.language.jvm.tasks.ProcessResources
import org.gradle.util.internal.VersionNumber

plugins {
    id("cn.enaium.fabric-multi-game")
}

fmg {
    common.set(project(":core"))
}

val imguiVersion = libs.versions.imgui.get()
// The MC modules' own version is this project's (`mc/gradle.properties`); the root build no
// longer carries a version of its own.
val mcVersion = version.toString()

subprojects {
    apply(plugin = "mc-publish")

    repositories {
        maven("https://jitpack.io")
    }


    val minecraftVersion = property("minecraft.version")
    version = "$minecraftVersion-$mcVersion+imgui.$imguiVersion"
    val publishing = gradle.startParameter.taskNames.any {
        it.split(":").any { split -> split.startsWith("publishToMaven") }
    }

    fun include(dependency: Any) {
        if (publishing) {
            return
        }
        dependencies.add("include", dependency)
    }

    dependencies {
        include(add("api", "io.github.spair:imgui-java-binding:$imguiVersion")!!)
        include(add("api", "io.github.spair:imgui-java-lwjgl3:$imguiVersion") {
            exclude(group = "org.lwjgl")
        })
        include(add("api", "io.github.spair:imgui-java-natives-windows:$imguiVersion")!!)
        include(add("api", "io.github.spair:imgui-java-natives-linux:$imguiVersion")!!)
        include(add("api", "io.github.spair:imgui-java-natives-macos:$imguiVersion")!!)

        if (VersionNumber.parse(minecraftVersion.toString()) < VersionNumber.parse("1.14")) {
            include(add("api", "com.github.Enaium:ImGui-LWJGL2:323f99019f")!!)
        }
    }

    // The shared `fabric.mod.json` template names the game dependency generically (`@game_id@` /
    // `@game_version@`); each module expands it to its own game. The multi-game plugin copies the
    // template and, in its own `eachFile`, writes the expanded metadata straight to the task's
    // output (it owns the game-independent placeholders, `@version@` and `@java_version@`), so the
    // game-specific ones are replaced once that processing has produced the file.
    tasks.named<ProcessResources>("processResources") {
        val gameId = "minecraft"
        val gameVersion = "${minecraftVersion.toString().substringBeforeLast('.')}.x"
        inputs.property("game_id", gameId)
        inputs.property("game_version", gameVersion)
        doLast {
            val metadata = destinationDir.resolve("fabric.mod.json")
            if (metadata.isFile) {
                metadata.writeText(
                    metadata.readText()
                        .replace("@game_id@", gameId)
                        .replace("@game_version@", gameVersion)
                )
            }
        }
    }
}