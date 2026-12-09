package cn.enaium.fabric.imgui.sdl3;

import imgui.ImDrawData;
import imgui.ImFontAtlas;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.ImVec4;
import imgui.type.ImInt;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import org.lwjgl.sdl.SDLBlendMode;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDLPixels;
import org.lwjgl.sdl.SDLRender;
import org.lwjgl.sdl.SDLSurface;
import org.lwjgl.sdl.SDL_Texture;
import org.lwjgl.sdl.SDL_Rect;
import org.lwjgl.sdl.SDL_Vertex;
import org.lwjgl.sdl.SDL_FColor;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * ImGui renderer implementation using the game's {@code SDL_Renderer}.
 *
 * <p>The port draws with {@code SDL_Renderer} ({@code SdlRenderer}), so the draw data is rendered the
 * same way the port draws its own textured geometry: {@code SDL_RenderGeometry} with an
 * {@code SDL_Vertex} buffer and an index buffer, the ImGui font atlas uploaded once as an SDL texture,
 * and {@code SDL_SetRenderClipRect} per draw command. This class owns all of that; the platform
 * backend ({@code imgui.sdl3.ImGuiImplSdl3}) owns the input and the display metrics, and the service
 * ({@link cn.enaium.fabric.imgui.DefaultImGui}) owns the context and the frame lifecycle.
 *
 * <p>The renderer is not available when the ImGui context is created (the game creates its window
 * afterwards), so {@link #init(long)} only records it and the font texture is uploaded lazily by
 * {@link #newFrame()} on the first frame that has one. Everything here runs on the game's render
 * thread.
 */
public final class ImGuiImplSdlRenderer {

    private static final Logger LOGGER = LoggerFactory.getLogger(ImGuiImplSdlRenderer.class);

    /** {@code sizeof(ImDrawVert)}: pos(2 floats), uv(2 floats), col(1 uint). */
    private static final int IM_DRAW_VERT_SIZE = 20;

    /** The game's {@code SDL_Renderer*}; zero until {@link #init(long)}. */
    private long renderer;

    private ByteBuffer atlasPixels;
    private int atlasWidth;
    private int atlasHeight;

    /** The font atlas as an SDL texture; created lazily, on the first frame that has a renderer. */
    private long texture;
    private SDL_Texture textureRef;

    private ByteBuffer vertexBuffer;
    private IntBuffer indexBuffer;
    private final SDL_Rect clipRect = SDL_Rect.malloc();
    private final ImVec4 clipRectValue = new ImVec4();

    private int lastVertexCount;
    private boolean errorLogged;

    /**
     * Binds the renderer this implementation draws into.
     *
     * @param renderer the game's {@code SDL_Renderer*}
     */
    public void init(long renderer) {
        this.renderer = renderer;
    }

    /**
     * Prepares the renderer for a frame: uploads the font atlas on the first frame. Must be called
     * after the platform backend produced the display metrics and before
     * {@link #renderDrawData(ImDrawData)}.
     */
    public void newFrame() {
        lastVertexCount = 0;
        if (renderer == 0) {
            return;
        }
        ensureTexture();
    }

    /** Vertices emitted by the last {@link #renderDrawData(ImDrawData)}; diagnostics. */
    public int lastVertexCount() {
        return lastVertexCount;
    }

    private void ensureTexture() {
        if (atlasPixels == null) {
            ImFontAtlas atlas = ImGui.getIO().getFonts();
            ImInt width = new ImInt();
            ImInt height = new ImInt();
            atlasPixels = atlas.getTexDataAsRGBA32(width, height);
            atlasWidth = width.get();
            atlasHeight = height.get();
            // A single texture: every draw command is rendered with the atlas, so the id only has to
            // be non-zero (this renderer ignores it and binds {@link #texture}).
            atlas.setTexID(1L);
        }
        if (texture != 0) {
            return;
        }
        SDL_Texture created = SDLRender.SDL_CreateTexture(renderer, SDLPixels.SDL_PIXELFORMAT_RGBA32,
                SDLRender.SDL_TEXTUREACCESS_STATIC, atlasWidth, atlasHeight);
        if (created == null) {
            if (!errorLogged) {
                errorLogged = true;
                LOGGER.error("SDL_CreateTexture for the ImGui atlas failed: {}", SDLError.SDL_GetError());
            }
            return;
        }
        texture = created.address();
        textureRef = created;
        SDLRender.SDL_SetTextureBlendMode(textureRef, SDLBlendMode.SDL_BLENDMODE_BLEND);
        // Linear: the atlas is scaled with the drawable on high-density windows.
        SDLRender.SDL_SetTextureScaleMode(textureRef, SDLSurface.SDL_SCALEMODE_LINEAR);
        if (!SDLRender.SDL_UpdateTexture(textureRef, null, atlasPixels, atlasWidth * 4)) {
            LOGGER.error("SDL_UpdateTexture for the ImGui atlas failed: {}", SDLError.SDL_GetError());
            SDLRender.SDL_DestroyTexture(textureRef);
            texture = 0;
            textureRef = null;
        }
    }

    /**
     * Renders one frame of ImGui draw data into the bound renderer.
     *
     * @param drawData the draw data {@code ImGui.render()} produced for the current frame
     */
    public void renderDrawData(ImDrawData drawData) {
        if (renderer == 0 || texture == 0 || drawData == null || !drawData.getValid()) {
            return;
        }
        drawDrawData(drawData);
        lastVertexCount = drawData.getTotalVtxCount();
    }

    private void drawDrawData(ImDrawData drawData) {
        // The port leaves its own draw colour (the last sprite's tint) in the renderer, and an
        // SDL_RenderGeometry vertex colour is modulated by it: reset to opaque white and to the whole
        // target, so the overlay's own colours are the only ones applied and the clip rects ImGui
        // sets are the only clipping.
        SDLRender.SDL_SetRenderDrawColorFloat(renderer, 1f, 1f, 1f, 1f);
        SDLRender.SDL_SetRenderViewport(renderer, null);
        SDLRender.SDL_SetRenderClipRect(renderer, null);
        SDLRender.SDL_SetRenderDrawBlendMode(renderer, SDLBlendMode.SDL_BLENDMODE_BLEND);
        // ImGui lays out in window points ("display size") and reports the drawable/window ratio as
        // the framebuffer scale; SDL_RenderGeometry has no such transform, so apply it here.
        ImGuiIO io = ImGui.getIO();
        float scaleX = io.getDisplayFramebufferScaleX();
        float scaleY = io.getDisplayFramebufferScaleY();
        if (scaleX <= 0 || scaleY <= 0) {
            scaleX = 1;
            scaleY = 1;
        }
        try {
            for (int list = 0; list < drawData.getCmdListsCount(); list++) {
                int vertexCount = drawData.getCmdListVtxBufferSize(list);
                int indexCount = drawData.getCmdListIdxBufferSize(list);
                if (vertexCount <= 0 || indexCount <= 0) {
                    continue;
                }
                ByteBuffer vertices = drawData.getCmdListVtxBufferData(list);
                ensureVertexCapacity(vertexCount);
                // The converted vertices live in this mod's own buffer: ImGuiJava reuses one buffer
                // for the vertex and the index data of a list, so the indices may only be fetched
                // after the vertices have been copied out.
                SDL_Vertex.Buffer sdlVertices = SDL_Vertex.create(MemoryUtil.memAddress(vertexBuffer), vertexCount);
                for (int vertex = 0; vertex < vertexCount; vertex++) {
                    int offset = vertex * IM_DRAW_VERT_SIZE;
                    SDL_Vertex converted = sdlVertices.get(vertex);
                    converted.position$().set(vertices.getFloat(offset) * scaleX,
                            vertices.getFloat(offset + 4) * scaleY);
                    converted.tex_coord().set(vertices.getFloat(offset + 8), vertices.getFloat(offset + 12));
                    int color = vertices.getInt(offset + 16);
                    SDL_FColor sdlColor = converted.color();
                    sdlColor.r((color & 0xFF) / 255.0f);
                    sdlColor.g(((color >>> 8) & 0xFF) / 255.0f);
                    sdlColor.b(((color >>> 16) & 0xFF) / 255.0f);
                    sdlColor.a(((color >>> 24) & 0xFF) / 255.0f);
                }

                ByteBuffer indices = drawData.getCmdListIdxBufferData(list);
                ensureIndexCapacity(indexCount);
                indexBuffer.clear();
                for (int index = 0; index < indexCount; index++) {
                    indexBuffer.put(indices.getShort(index * 2) & 0xFFFF);
                }
                indexBuffer.flip();

                int commandCount = drawData.getCmdListCmdBufferSize(list);
                for (int command = 0; command < commandCount; command++) {
                    int elementCount = drawData.getCmdListCmdBufferElemCount(list, command);
                    int indexOffset = drawData.getCmdListCmdBufferIdxOffset(list, command);
                    if (elementCount <= 0 || indexOffset < 0 || indexOffset >= indexCount) {
                        continue;
                    }
                    drawData.getCmdListCmdBufferClipRect(clipRectValue, list, command);
                    int x = Math.round(clipRectValue.x * scaleX);
                    int y = Math.round(clipRectValue.y * scaleY);
                    int right = Math.round(clipRectValue.z * scaleX);
                    int bottom = Math.round(clipRectValue.w * scaleY);
                    if (right <= x || bottom <= y) {
                        continue;
                    }
                    clipRect.set(x, y, right - x, bottom - y);
                    SDLRender.SDL_SetRenderClipRect(renderer, clipRect);
                    indexBuffer.position(indexOffset);
                    indexBuffer.limit(Math.min(indexOffset + elementCount, indexCount));
                    if (!SDLRender.SDL_RenderGeometry(renderer, textureRef, sdlVertices, indexBuffer)
                            && !errorLogged) {
                        errorLogged = true;
                        LOGGER.error("SDL_RenderGeometry (ImGui overlay) failed: {}", SDLError.SDL_GetError());
                    }
                }
            }
        } finally {
            SDLRender.SDL_SetRenderClipRect(renderer, null);
            // The game's frame path resets the blend mode when it starts drawing; leaving the
            // renderer in the state the state cache does not know would make its first draw of the
            // next frame skip a needed SDL call.
            SDLRender.SDL_SetRenderDrawBlendMode(renderer, SDLBlendMode.SDL_BLENDMODE_NONE);
            if (indexBuffer != null) {
                indexBuffer.clear();
            }
        }
    }

    private void ensureVertexCapacity(int vertexCount) {
        int bytes = vertexCount * SDL_Vertex.SIZEOF;
        if (vertexBuffer == null || vertexBuffer.capacity() < bytes) {
            if (vertexBuffer != null) {
                MemoryUtil.memFree(vertexBuffer);
            }
            vertexBuffer = MemoryUtil.memAlloc(bytes);
        }
    }

    private void ensureIndexCapacity(int indexCount) {
        if (indexBuffer == null || indexBuffer.capacity() < indexCount) {
            if (indexBuffer != null) {
                MemoryUtil.memFree(indexBuffer);
            }
            indexBuffer = MemoryUtil.memAllocInt(indexCount);
        }
    }

    /** Releases the texture and the native buffers held by this renderer. */
    public void dispose() {
        if (textureRef != null) {
            SDLRender.SDL_DestroyTexture(textureRef);
            textureRef = null;
            texture = 0;
        }
        if (vertexBuffer != null) {
            MemoryUtil.memFree(vertexBuffer);
            vertexBuffer = null;
        }
        if (indexBuffer != null) {
            MemoryUtil.memFree(indexBuffer);
            indexBuffer = null;
        }
        clipRect.free();
        renderer = 0;
        atlasPixels = null;
        lastVertexCount = 0;
    }
}
