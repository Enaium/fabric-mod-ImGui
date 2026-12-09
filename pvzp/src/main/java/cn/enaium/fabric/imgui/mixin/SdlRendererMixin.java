package cn.enaium.fabric.imgui.mixin;

import cn.enaium.fabric.imgui.ImGuiOverlay;
import cn.enaium.fabricpvz.portable.pvzp.platform.sdl.SdlRenderer;
import org.lwjgl.sdl.SDLRender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the ImGui overlay over the whole window once the game has composited its frame.
 *
 * <p>{@code compositeToOutput} is the port's "the frame is complete" point: every widget (including
 * the deferred overlays and the cursor) has been drawn into the logical canvas and the canvas has just
 * been blitted into the drawable. Drawing at the method's return therefore puts the overlay after the
 * composite instead of into the 800x600 canvas, so it also covers the letterbox bars the canvas is
 * centred in. The window is bound explicitly: {@code compositeToOutput} ends by binding the canvas
 * back (and, in the 1:1 case, returns with SDL's logical presentation enabled), which is also the
 * state the next frame expects, so it is restored after the overlay.
 *
 * <p>Injection is injector-required: the overlay is the mod's whole purpose, so a game that no longer
 * has this method has to fail at load rather than silently drop it.
 */
@Mixin(SdlRenderer.class)
public abstract class SdlRendererMixin {

    /** {@code SdlRenderer::compositeToOutput} - the frame has just reached the window. */
    @Inject(method = "compositeToOutput()V", at = @At("RETURN"))
    private void imgui$drawOverlay(CallbackInfo ci) {
        SdlRenderer self = (SdlRenderer) (Object) this;
        long renderer = self.handle();
        int width = self.presentedWidth();
        int height = self.presentedHeight();
        if (width <= 0 || height <= 0) {
            width = self.logicalWidth();
            height = self.logicalHeight();
        }
        if (renderer == 0 || width <= 0 || height <= 0) {
            return;
        }
        SDLRender.SDL_SetRenderTarget(renderer, null);
        SDLRender.SDL_SetRenderLogicalPresentation(
                renderer, 0, 0, SDLRender.SDL_LOGICAL_PRESENTATION_DISABLED);
        try {
            ImGuiOverlay.get().renderFrame(renderer, width, height);
        } finally {
            // compositeToOutput's own "0 = the canvas" binding (or the window with SDL's 800x600
            // logical presentation in the 1:1 case): the next frame draws into the canvas again.
            self.setRenderTarget(0);
        }
    }
}
