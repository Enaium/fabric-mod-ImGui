/*
 * Copyright 2026 Enaium
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package cn.enaium.fabric.imgui.font;

import imgui.ImFont;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.ImVec2;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The atlas of the backends of the binding has to hold every character before the first frame: the atlas
 * is locked while a frame is built (the backends do not support the texture updates of ImGui 1.92, so
 * nothing can be loaded into it then), and a character that is not in the atlas is drawn as the fallback
 * character, which is the `?` a missing glyph shows as.
 *
 * @author Enaium
 */
class ImGuiFontsTest {

    /**
     * Whether the system has a font that can render the text, only then can the atlas hold it.
     */
    private static boolean hasSystemFont(Locale locale, String text) {
        for (String name : ImGuiFonts.systemFontNames(locale)) {
            for (SystemFonts.FontFile font : SystemFonts.findFontFiles(name)) {
                if (SystemFonts.supports(font, text)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void theRequiredTextHoldsTheRangesOfTheAtlas() {
        ImGui.createContext();
        try {
            String text = ImGuiFonts.requiredText(ImGui.getIO().getFonts());

            assertTrue(text.contains("A"), "the default range is not covered");
            assertTrue(text.contains("中"), "the simplified chinese range is not covered");
            assertTrue(text.contains("鹃"), "the character that was drawn as ? is not covered");
            assertTrue(text.contains("あ"), "the japanese range is not covered");
            assertTrue(text.contains("한"), "the korean range is not covered");
        } finally {
            ImGui.destroyContext();
        }
    }

    @Test
    void everyCharacterOfTheLanguageIsInTheAtlas() {
        Locale locale = Locale.getDefault();
        String probe = ImGuiFonts.probeText(locale);
        String text = "zh".equals(locale.getLanguage()) ? probe + "鹃诡疣" : probe;

        Assumptions.assumeTrue(hasSystemFont(locale, text), "no font of " + locale.getLanguage() + " is installed");

        ImGui.createContext();
        try {
            ImGuiIO io = ImGui.getIO();
            io.setIniFilename(null);
            io.setDisplaySize(new ImVec2(1280f, 720f));

            // the wrapper adds a default font and builds the atlas before the app adds its own fonts
            io.getFonts().addFontDefault();
            io.getFonts().build();

            ImFont font = ImGuiFonts.load(io.getFonts(), new ImGuiFonts.Request(16f, null, locale, "test"));
            assertNotNull(font, "no font was built");

            // a frame locks the atlas, so this is what a window draws with
            ImGui.newFrame();
            ImGui.pushFont(font, 16f);

            float fallback = ImGui.calcTextSizeX(String.valueOf((char) ImGui.getFont().getFallbackChar()));
            for (int index = 0; index < text.length(); index++) {
                assertEquals(
                        0, ImGuiFonts.preload(font, 16f, String.valueOf(text.charAt(index))),
                        String.format("U+%04X is not in the font", (int) text.charAt(index))
                );
                assertNotEquals(
                        fallback, ImGui.calcTextSizeX(String.valueOf(text.charAt(index))),
                        String.format("U+%04X is not in the atlas and is drawn as the fallback character", (int) text.charAt(index))
                );
            }

            ImGui.popFont();
            ImGui.endFrame();
        } finally {
            ImGui.destroyContext();
        }
    }

    @Test
    void aFontThatIsReadFromAStreamIsWrittenToATemporaryFile() throws IOException {
        File file = ImGuiFonts.temporaryFont(new ByteArrayInputStream(new byte[]{1, 2, 3}), ".bin");
        try {
            assertEquals(3, file.length());
            assertTrue(file.exists());
        } finally {
            file.delete();
        }
    }
}
