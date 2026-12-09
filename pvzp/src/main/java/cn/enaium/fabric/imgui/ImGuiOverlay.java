package cn.enaium.fabric.imgui;

import cn.enaium.fabric.imgui.ImGuiRenderable;
import cn.enaium.fabricpvz.portable.sexy.SexyAppBase;
import imgui.ImGui;
import static cn.enaium.fabric.imgui.FabricImGui.IMGUI;
import imgui.ImGuiIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The ImGui runtime of the mod: one core {@link cn.enaium.fabric.imgui.ImGuiService} (the context and
 * the frame lifecycle), the overlay's own content as an {@link ImGuiRenderable}, and the SDL3 platform
 * backend, which translates the game's SDL events into ImGui input.
 *
 * <p>Frames are drawn over the whole window: after the game has composited its 4:3 canvas into the
 * window ({@code SdlRenderer.compositeToOutput}), the {@code SdlRendererMixin} binds the window and
 * calls {@link #renderFrame} with the drawable size as ImGui's display size. The overlay therefore
 * covers the letterbox bars too.
 *
 * <p>Everything here runs on the game's render thread: the event hook of {@code SdlPlatform.pollEvent}
 * and {@code SdlRenderer.compositeToOutput} are called from the frame loop, never concurrently.
 */
public final class ImGuiOverlay {

    private static final Logger LOGGER = LoggerFactory.getLogger("fabric-gui-imgui-pvzp");

    private static final ImGuiOverlay INSTANCE = new ImGuiOverlay();

    /** Core's global service (this module's {@link DefaultImGui}); the SDL backends live behind it. */

    /** This overlay's content, handed to the service once per frame: every renderable a mod added. */
    private final ImGuiRenderable renderable = this::drawRenderables;

    /** Windows other PvZ mods asked the overlay to draw, in registration order. */
    private final java.util.List<ImGuiRenderable> renderables = new java.util.concurrent.CopyOnWriteArrayList<>();

    private SexyAppBase app;

    private long eventCount;
    private long lastEventLogNanos = System.nanoTime();
    private long lastLogNanos;
    private int frameCount;
    private int displayWidth;
    private int displayHeight;

    private ImGuiOverlay() {
    }

    public static ImGuiOverlay get() {
        return INSTANCE;
    }

    /**
     * Creates the ImGui context through core's service and builds the font atlas. Called once, from
     * the mod initializer; no renderer is needed for this part.
     */
    public void initialize() {
        if (IMGUI.isCreated()) {
            return;
        }
        IMGUI.create(0);
        LOGGER.info("ImGui {} context created through the core service", ImGui.getVersion());
    }

    /**
     * Forwards one SDL event (its {@code SDL_Event*} address) to the SDL3 platform backend. Called by
     * {@code SdlPlatformMixin} for every event the game polls, before the game translates it.
     */
    public void processEvent(long address) {
        if (!((DefaultImGui) IMGUI).processEvent(address)) {
            return;
        }
        eventCount++;
        long now = System.nanoTime();
        if (now - lastEventLogNanos >= 1_000_000_000L) {
            lastEventLogNanos = now;
            LOGGER.info("ImGui SDL3 platform events: {} total", eventCount);
        }
    }

    /**
     * Runs one ImGui frame over the whole window.
     *
     * @param renderer the game's {@code SDL_Renderer*}
     * @param width    the window drawable width in pixels
     * @param height   the window drawable height in pixels
     */
    public void renderFrame(long renderer, int width, int height) {
        if (!IMGUI.isCreated() || renderer == 0 || width <= 0 || height <= 0) {
            return;
        }
        displayWidth = width;
        displayHeight = height;

        long now = System.nanoTime();
        ((DefaultImGui) IMGUI).setFrameTarget(renderer, width, height);
        IMGUI.draw(renderable);
        frameCount++;

        if (frameCount == 1 || now - lastLogNanos >= 5_000_000_000L) {
            lastLogNanos = now;
            LOGGER.info("ImGui overlay frame {}: {} vertices, {} FPS, display {}x{}",
                    frameCount, ((DefaultImGui) IMGUI).lastVertexCount(), String.format("%.1f", ImGui.getIO().getFramerate()),
                    displayWidth, displayHeight);
        }
    }

    /** The overlay's content: every window a mod registered, in registration order. */
    private void drawRenderables(ImGuiIO io) {
        for (ImGuiRenderable aRenderable : renderables) {
            aRenderable.render(io);
        }
    }

    /**
     * Registers a window for the overlay to draw every frame. PvZ mods that want ImGui content call
     * this once (at mod initialisation) and draw their windows in the renderable; the overlay owns the
     * context, the frame and the input.
     *
     * @param theRenderable the content, called once per frame on the game's render thread
     */
    public static void addRenderable(ImGuiRenderable theRenderable) {
        if (theRenderable != null) {
            INSTANCE.renderables.add(theRenderable);
        }
    }

    /** Removes a renderable registered with {@link #addRenderable}. */
    public static void removeRenderable(ImGuiRenderable theRenderable) {
        INSTANCE.renderables.remove(theRenderable);
    }
}
