The first release of the ImGui overlay for PvZ-Portable.

- Renders ImGui 1.92.7.1 into the game's SDL3 renderer (`SDL_RenderGeometry`), as an overlay on top
  of the presented frame.
- Draws over the whole window, after the port has composited its 4:3 canvas into the drawable, so the
  overlay also covers the letterbox bars; the draw data is scaled from ImGui's window-point layout to
  the drawable pixels.
- Built on the shared `core` module (`ImGuiService`/`ImGuiRenderable`), the same contract the
  Minecraft modules implement.
- Uses imgui-java's SDL3 platform backend (`ImGuiImplSdl3`): every SDL event the game polls is also
  fed to ImGui, and ImGui's display metrics and delta time come from that backend. The drawing stays
  the module's own `SDL_RenderGeometry` pipeline.
- Mouse and keyboard input reach ImGui through the SDL event stream; while the overlay has focus the
  port's own event dispatch is kept from also acting on it.
