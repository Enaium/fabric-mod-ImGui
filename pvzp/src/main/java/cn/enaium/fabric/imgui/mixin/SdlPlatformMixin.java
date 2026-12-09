package cn.enaium.fabric.imgui.mixin;

import cn.enaium.fabric.imgui.ImGuiOverlay;
import cn.enaium.fabricpvz.portable.pvzp.platform.sdl.SdlPlatform;
import org.lwjgl.sdl.SDLEvents;
import org.lwjgl.sdl.SDL_Event;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Feeds every SDL event the game polls to the overlay's SDL3 platform backend.
 *
 * <p>{@code SdlPlatform.pollEvent} is the port's single {@code SDL_PollEvent} call, so redirecting it
 * sees every event exactly once, before the game translates it into a {@code PlatformEvent}. The
 * event is not modified and the game's own translation still runs; the backend only copies what it
 * needs into ImGui's input queue. This is the same hook the Minecraft 26.3 module uses on its
 * {@code SDLEventHandler}.
 */
@Mixin(SdlPlatform.class)
public abstract class SdlPlatformMixin {

    /** {@code SDLEvents.SDL_PollEvent(mEvent)} inside {@code SdlPlatform.pollEvent}. */
    @Redirect(method = "pollEvent", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/sdl/SDLEvents;SDL_PollEvent(Lorg/lwjgl/sdl/SDL_Event;)Z"))
    private boolean imgui$pollEvent(SDL_Event event) {
        boolean polled = SDLEvents.SDL_PollEvent(event);
        if (polled) {
            ImGuiOverlay.get().processEvent(event.address());
        }
        return polled;
    }
}
