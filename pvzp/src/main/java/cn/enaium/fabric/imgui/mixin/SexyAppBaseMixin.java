package cn.enaium.fabric.imgui.mixin;

import cn.enaium.fabric.imgui.ImGuiOverlay;
import cn.enaium.fabricpvz.portable.sexy.SexyAppBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The overlay's game-lifecycle hook: the ImGui context comes up with the game and goes away with it.
 *
 * <p>Input is not intercepted: the platform backend forwards the raw SDL events to ImGui and the
 * game still receives every one of them, so the overlay never blocks gameplay.
 */
@Mixin(SexyAppBase.class)
public abstract class SexyAppBaseMixin {

    /** The game's start: the ImGui context comes up before the main loop runs. */
    @Inject(method = "start", at = @At("HEAD"))
    private void imgui$start(CallbackInfo ci) {
        ImGuiOverlay.get().initialize();
    }

    /** The game's shutdown: ImGui and its SDL3 platform go away with the game. */
    @Inject(method = "shutdown", at = @At("HEAD"))
    private void imgui$shutdown(CallbackInfo ci) {
        cn.enaium.fabric.imgui.FabricImGui.IMGUI.dispose();
    }

}
