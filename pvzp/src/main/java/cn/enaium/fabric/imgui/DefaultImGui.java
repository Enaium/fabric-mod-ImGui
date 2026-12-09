package cn.enaium.fabric.imgui;

import cn.enaium.fabric.imgui.sdl3.ImGuiImplSdlRenderer;
import imgui.ImDrawData;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiConfigFlags;
import imgui.sdl3.ImGuiImplSdl3;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLRender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The game's implementation of core's {@link ImGuiService}: core owns the context and the frame
 * lifecycle ({@code newFrame} / renderable / {@code render}), this class drives the SDL3 platform
 * backend and hands the resulting draw data to the SDL renderer implementation.
 *
 * <p>The input and the display metrics come from imgui-java's {@link ImGuiImplSdl3} platform
 * backend; the drawing stays on {@code SDL_Renderer}, which that backend does not cover, and lives in
 * {@link ImGuiImplSdlRenderer}: the font atlas, the vertex/index conversion, the per-command clip
 * rects and the {@code SDL_RenderGeometry} calls.
 *
 * <p>The window/renderer are not available when the context is created (the mod initializer runs
 * before the game's window exists), so the platform backend and the draw pipeline are brought up on
 * the first frame that supplies one; the frame target is {@link #setFrameTarget(long, int, int)}.
 * Everything here runs on the game's render thread.
 */
public final class DefaultImGui extends ImGuiService {

    private static final Logger LOGGER = LoggerFactory.getLogger("fabric-gui-imgui-pvzp");

    /**
     * The SDL3 platform backend: it owns the input translation (mouse, keys, text, focus, gamepads)
     * and the display metrics.
     */
    private final ImGuiImplSdl3 platform = new ImGuiImplSdl3();

    /** The {@code SDL_Renderer} draw pipeline: font atlas, vertices, indices and clip rects. */
    private final ImGuiImplSdlRenderer sdlRenderer = new ImGuiImplSdlRenderer();

    private boolean platformInitialized;
    private boolean platformInitFailed;

    /** The renderer and display size of the frame being drawn; set by {@link #setFrameTarget}. */
    private long renderer;
    private int displayWidth;
    private int displayHeight;

    public DefaultImGui(String id) {
        super(id);
    }

    /**
     * @deprecated the core instantiates a service with the mod id: use {@link #DefaultImGui(String)}.
     */
    @Deprecated
    public DefaultImGui() {
        // No id: the overlay has nothing worth persisting, so no imgui.ini next to the game directory.
        super(null);
    }

    @Override
    public void configure(ImGuiIO io) {
        super.configure(io);
        // The overlay is driven by the game's own key events, so ImGui has to accept keyboard
        // navigation there (core's defaults only enable docking).
        io.addConfigFlags(ImGuiConfigFlags.NavEnableKeyboard);
    }

    @Override
    public void init(long handle) {
        // The platform backend and the draw pipeline need the game's window and renderer, which do
        // not exist yet: the mod initializer runs before the game creates them. They are brought up
        // on the first frame that supplies a renderer (see ensurePlatform).
    }

    /**
     * The renderer became available: brings up the SDL3 platform backend and the draw pipeline
     * against the game's window. Called from the render thread on the first frame; a window-less
     * renderer is retried next frame.
     */
    private boolean ensurePlatform() {
        if (platformInitialized) {
            return true;
        }
        if (platformInitFailed) {
            return false;
        }
        long window = SDLRender.SDL_GetRenderWindow(renderer);
        if (window == 0) {
            return false;
        }
        platformInitFailed = !platform.initForSDLRenderer(window, renderer);
        platformInitialized = !platformInitFailed;
        if (platformInitialized) {
            sdlRenderer.init(renderer);
            LOGGER.info("SDL3 platform backend initialised: window 0x{}, renderer 0x{}",
                    Long.toHexString(window), Long.toHexString(renderer));
        } else {
            LOGGER.error("ImGuiImplSdl3.initForSDLRenderer failed: {}", SDLError.SDL_GetError());
        }
        return platformInitialized;
    }

    /**
     * Forwards one SDL event (its {@code SDL_Event*} address) to the platform backend. Called for
     * every event the game polls, before the game translates it.
     *
     * @return true if the platform backend was running and consumed the event
     */
    public boolean processEvent(long address) {
        return platformInitialized && platform.processEvent(address);
    }

    /**
     * Names the renderer and the display size of the next frame.
     *
     * @param renderer     the game's {@code SDL_Renderer*}
     * @param displayWidth the drawable width the frame is drawn into, in pixels
     * @param displayHeight the drawable height the frame is drawn into, in pixels
     */
    public void setFrameTarget(long renderer, int displayWidth, int displayHeight) {
        this.renderer = renderer;
        this.displayWidth = displayWidth;
        this.displayHeight = displayHeight;
    }

    /** Vertices emitted by the last {@link #draw(ImGuiRenderable)}; diagnostics. */
    public int lastVertexCount() {
        return sdlRenderer.lastVertexCount();
    }

    @Override
    public void draw(ImGuiRenderable renderable) {
        if (!isCreated() || renderer == 0 || displayWidth <= 0 || displayHeight <= 0) {
            return;
        }
        if (!ensurePlatform()) {
            return;
        }

        // The platform backend owns the display size, the framebuffer scale and the delta time
        // (it queries the window every frame); the draw pipeline only consumes the resulting draw
        // data.
        sdlRenderer.newFrame();
        platform.newFrame();

        ImGuiIO io = ImGui.getIO();
        ImGui.newFrame();
        renderable.render(io);
        ImGui.render();

        ImDrawData drawData = ImGui.getDrawData();
        if (drawData != null && drawData.getValid()) {
            sdlRenderer.renderDrawData(drawData);
        }
    }

    @Override
    public void dispose() {
        if (platformInitialized) {
            platform.shutdown();
            platformInitialized = false;
        }
        sdlRenderer.dispose();
        super.dispose();
    }
}
