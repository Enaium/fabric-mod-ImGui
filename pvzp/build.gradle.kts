import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.gradle.api.tasks.SourceSetContainer

plugins {
    id("cn.enaium.fabricpvz.loom")
    id("pvzp-publish")
    // The PvZ module is published to Maven Central as its own artifact (`fabric-gui-imgui-pvzp`).
    id("maven-central-publish")
}

// The module's own version, from `pvzp/gradle.properties` (the repository's `version` is the
// Minecraft mod line's, kept in `mc/`). A project-directory gradle.properties sets the project
// version itself; `providers.gradleProperty` only reads the root/user-home files. The ImGui runtime
// is the suffix, as in the MC modules.
val baseVersion = version.toString()
val imguiVersion = libs.versions.imgui.get()
version = "$baseVersion+imgui.$imguiVersion"

group = "cn.enaium.fabricpvz"
description = "ImGui for PvZ-Portable: renders an ImGui overlay in the game's SDL3 renderer"

// The five imgui artifacts the runtime is made of. Their ids - what Fabric Loader registers each
// nested mod under, and what the toolchain derives from each jar's file name - are the artifact
// names: each jar is one mod of its own, as in a Minecraft module's jar.
val imguiModules = listOf(
    "imgui-java-binding",
    "imgui-java-lwjgl3",
    "imgui-java-natives-windows",
    "imgui-java-natives-linux",
    "imgui-java-natives-macos",
)

dependencies {
    // The game distribution this mod is built against (the version package of PvZ-Portable's release).
    pvz("cn.enaium.fabricpvz:pvz-portable:1.2.5")

    // The shared module: the ImGuiService/ImGuiRenderable contract this mod implements, and (through
    // its `api` dependency) the imgui-java binding the mod compiles against. It is this repository's
    // source module, not a standalone mod: its classes are merged into this mod's jar below, so it is
    // compile-only here - putting it on the launch class path as well would load the same classes in
    // two class loaders (the launcher's and the mod loader's) and break the FabricImGui.IMGUI cast.
    compileOnly(project(":core"))

    // The ImGui runtime: the binding, the LWJGL3 platform module (which carries the SDL3 backend this
    // mod drives, `imgui.sdl3.ImGuiImplSdl3`) and the native libraries of the three desktop
    // platforms - the same artifacts the Minecraft modules declare. They travel *nested* in this
    // mod's jar (`include` below), not merged into it: nesting is what a mod jar does with another
    // mod, it keeps the jar's own classes its own, and the runtime's LWJGL version never shadows the
    // game's (3.4.3). `runtimeOnly` (transitive) keeps the development run, which launches from the
    // source-set output, seeing them; players get the nested copies. The imgui artifacts themselves
    // carry no LWJGL classes. The toolchain nests an included jar that carries no `fabric.mod.json`
    // (these are libraries, not mods) with a generated minimal one, so the loader reads each of them
    // as a mod of its own instead of dropping it.
    for (module in imguiModules) {
        val coordinate = "io.github.spair:$module:$imguiVersion"
        compileOnly(coordinate)
        runtimeOnly(coordinate)
        add("include", coordinate)
    }
}

// The dev run launches the mod from its source-set output, not from the jar, and core is
// compile-only there: its classes directory is added to the main output so the run (and only it)
// sees one copy of core, in the mod's own class space. The jar gets the same classes through
// `tasks.jar` below.
sourceSets.main {
    output.dir(file("../core/build/classes/java/main"))
}


// The shared metadata template, the mixin configuration shape and the icon all live in `core`:
// they are what every module of this repository ships, with only the game- and platform-specific
// values filled in here. The Minecraft modules get the same files through the multi-game plugin.
val coreResources = project(":core").extensions.getByType(SourceSetContainer::class.java)
    .getByName("main").resources
val modVersion = project.version.toString()

tasks.processResources {
    inputs.property("version", modVersion)
    from(coreResources) {
        include("fabric.mod.json", "fabric-gui-imgui.mixins.json", "assets/**")
    }

    doLast {
        val directory = destinationDir
        val tokens = mapOf(
            // `@version@` is the build's version the loader has to see (the metadata has to agree
            // with the jar it came from).
            "version" to modVersion,
            // The game this module is for, as the distribution the build names below.
            "game_id" to "pvz-portable",
            "game_version" to "1.2.5",
            // The runtime this module's mixins and class files are built for.
            "java_version" to "25",
        )

        val metadataFile = directory.resolve("fabric.mod.json")
        var metadata = metadataFile.readText()
        tokens.forEach { (token, value) -> metadata = metadata.replace("@$token@", value) }

        // What only the PvZ port has: its own identity. Everything else - the
        // game dependency, the version, the mixin list and the icon - comes from the template.
        @Suppress("UNCHECKED_CAST")
        val mod = JsonSlurper().parseText(metadata) as MutableMap<String, Any?>
        mod["id"] = "fabric-gui-imgui-pvzp"
        mod["name"] = "Fabric GUI ImGui for PvZ-Portable"
        mod["description"] = "Renders an ImGui overlay inside PvZ-Portable through the game's own SDL3 renderer. F1 toggles it."
        mod["license"] = "Apache-2.0"
        mod["environment"] = "client"
        metadataFile.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(mod)))

        // The mixin configuration keeps the shared file name; this module's package and mixins are
        // filled in the way the multi-game plugin fills them for each Minecraft module.
        val mixinsFile = directory.resolve("fabric-gui-imgui.mixins.json")
        @Suppress("UNCHECKED_CAST")
        val mixins = JsonSlurper().parseText(mixinsFile.readText()) as MutableMap<String, Any?>
        mixins["package"] = "cn.enaium.fabric.imgui.mixin"
        mixins["compatibilityLevel"] = "JAVA_25"
        mixins["mixins"] = listOf("SdlRendererMixin", "SdlPlatformMixin", "SexyAppBaseMixin")
        mixinsFile.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(mixins)))
    }
}

tasks.jar {
    // `core` is this repository's shared module, not a standalone mod: its classes travel in this
    // jar (the Minecraft modules get them merged by the multi-game toolchain the same way). Its
    // resources arrive through `processResources` above, so only its classes are added here.
    from(project(":core").extensions.getByType(SourceSetContainer::class.java).getByName("main").output.classesDirs)
    manifest {
        attributes(
            "Implementation-Title" to "fabric-gui-imgui-pvzp",
            "Implementation-Version" to project.version,
            "Fabric-Mod-Id" to "fabric-gui-imgui-pvzp",
        )
    }
}
