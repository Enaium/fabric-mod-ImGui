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
import imgui.ImFontAtlas;
import imgui.ImFontConfig;
import imgui.ImGui;
import imgui.ImGuiIO;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The font of an ImGui atlas: a bundled font, merged with the font of the system that really renders the
 * language, with every character of the atlas ranges loaded before the first frame.
 * <p>
 * The backends of the binding do not support the texture updates of ImGui 1.92, so the atlas is locked
 * while a frame is built: a character that is not in the atlas by then is drawn as `?`. Every character
 * has to be loaded before the first frame, and a font that was given no glyph ranges loads the characters
 * of the default ranges only.
 *
 * @author Enaium
 */
public final class ImGuiFonts {
    /**
     * The configurations are kept alive, a temporary one can be collected while ImGui is still reading it.
     */
    private static final ImFontConfig BUNDLED_CONFIG = new ImFontConfig();
    private static final ImFontConfig MERGED_CONFIG = new ImFontConfig();

    private ImGuiFonts() {
    }

    /**
     * What {@link #load} draws the windows with: the size, the bundled font, the language the font of the
     * system is picked for, and the name it logs with.
     */
    public static final class Request {
        private final float size;
        private final File bundledFont;
        private final Locale locale;
        private final String tag;

        public Request(float size, File bundledFont, Locale locale, String tag) {
            this.size = size;
            this.bundledFont = bundledFont;
            this.locale = locale == null ? Locale.getDefault() : locale;
            this.tag = tag == null ? "ImGuiFonts" : tag;
        }

        public float getSize() {
            return size;
        }

        /**
         * The font that ships with the app, or null to only use a font of the system.
         */
        public File getBundledFont() {
            return bundledFont;
        }

        public Locale getLocale() {
            return locale;
        }

        /**
         * The prefix of the messages, so the log names the app that built the font.
         */
        public String getTag() {
            return tag;
        }
    }

    /**
     * Adds the bundled font of the request and merges a font of the system that renders the language of the
     * request into it, loads every character of the ranges of the atlas into the font and builds the atlas.
     * <p>
     * The default font of the context is not replaced, so every other window keeps the font it had.
     *
     * @return the font to draw the windows with, or null when neither the bundled nor a font of the system
     * is available
     */
    public static ImFont load(ImFontAtlas atlas, Request request) {
        ImGuiIO io = ImGui.getIO();

        // Do not replace the default font of the context, otherwise every other window would use it too. The
        // wrapper is never null, so the pointer has to be checked.
        ImFont fontDefault = io.getFontDefault();
        if (fontDefault == null || fontDefault.ptr == 0L) {
            io.setFontDefault(atlas.addFontDefault());
        }

        // The glyph ranges are not given to the atlas: the binding releases the array right after the call
        // while the atlas reads the ranges of a font not before it is built, so what it would read is the
        // memory the array had, not the ranges. The characters are loaded by preload instead.
        ImFont bundled = null;
        if (request.getBundledFont() != null) {
            try {
                bundled = atlas.addFontFromFileTTF(
                        request.getBundledFont().getAbsolutePath(), request.getSize(), BUNDLED_CONFIG
                );
            } catch (Throwable e) {
                System.err.println(request.getTag() + ": unable to load the bundled font: " + e);
            }
        }

        ImFont system = addSystemFont(atlas, request, bundled != null);

        ImFont font = bundled != null ? bundled : system;

        if (font != null) {
            String required = requiredText(atlas);
            int missing = preload(font, request.getSize(), required);
            System.out.println(
                    request.getTag() + ": the font atlas holds " + (required.length() - missing) + " of " +
                            required.length() + " characters, " + missing + " of them are not in the fonts"
            );
        }

        atlas.build();
        return font;
    }

    /**
     * Every character of the ranges of the atlas, which are the scripts ImGui knows. The ranges are asked of
     * the atlas, they cannot be passed to a font (see {@link #load}).
     */
    public static String requiredText(ImFontAtlas atlas) {
        BitSet required = new BitSet();
        for (short[] ranges : Arrays.asList(
                atlas.getGlyphRangesDefault(),
                atlas.getGlyphRangesGreek(),
                atlas.getGlyphRangesKorean(),
                atlas.getGlyphRangesJapanese(),
                atlas.getGlyphRangesChineseFull(),
                atlas.getGlyphRangesChineseSimplifiedCommon(),
                atlas.getGlyphRangesCyrillic(),
                atlas.getGlyphRangesThai(),
                atlas.getGlyphRangesVietnamese()
        )) {
            // The arrays of the binding are the pairs of a range, they have no terminating zero.
            for (int index = 0; index < ranges.length - 1; index += 2) {
                int from = ranges[index] & 0xFFFF;
                int to = ranges[index + 1] & 0xFFFF;
                required.set(from, to + 1);
            }
        }

        StringBuilder text = new StringBuilder(required.cardinality());
        for (int code = 0; code < 0x10000; code++) {
            if (required.get(code)) {
                text.append((char) code);
            }
        }
        return text.toString();
    }

    /**
     * Loads the glyphs of every character of the text into the atlas by measuring it, a character that was
     * never measured is not in the atlas.
     *
     * @return how many characters of the text the font cannot render, a character of a font that did not
     * make it into the atlas keeps the advance of the fallback character
     */
    public static int preload(ImFont font, float size, CharSequence text) {
        String all = text.toString();
        font.calcTextSizeAX(size, Float.MAX_VALUE, 0f, all);

        short fallback = font.getFallbackChar();
        if (fallback == 0) {
            return 0;
        }
        float fallbackAdvance = font.calcTextSizeAX(size, Float.MAX_VALUE, 0f, String.valueOf((char) fallback));

        int missing = 0;
        for (int index = 0; index < all.length(); index++) {
            if (font.calcTextSizeAX(size, Float.MAX_VALUE, 0f, String.valueOf(all.charAt(index))) == fallbackAdvance) {
                missing++;
            }
        }
        return missing;
    }

    /**
     * The names of the fonts of the system that can render the language of the locale, in the order they are
     * tried. Simplified characters are used for Chinese, so a traditional only font is skipped.
     */
    public static List<String> systemFontNames(Locale locale) {
        String language = locale.getLanguage();
        if ("zh".equals(language)) {
            return Arrays.asList(
                    "PingFang SC", "PingFang", "Hiragino Sans GB", "STHeiti", "Heiti SC", "Songti SC", "Songti",
                    "Arial Unicode", "Microsoft YaHei", "msyh", "SimSun", "simsun", "SimHei", "Noto Sans CJK SC",
                    "Noto Sans SC", "Source Han Sans", "sourcehan", "WenQuanYi Micro Hei", "WenQuanYi Zen Hei",
                    "wqy", "Droid Sans Fallback", "Noto Sans CJK"
            );
        }
        if ("ja".equals(language)) {
            return Arrays.asList(
                    "Hiragino Sans", "Yu Gothic", "Meiryo", "Noto Sans CJK JP", "Source Han Sans", "sourcehan",
                    "IPAGothic", "IPAPGothic", "TakaoGothic", "VL Gothic", "Noto Sans JP"
            );
        }
        if ("ko".equals(language)) {
            return Arrays.asList(
                    "Apple SD Gothic Neo", "Malgun Gothic", "Noto Sans CJK KR", "Source Han Sans", "sourcehan",
                    "NanumGothic", "NanumBarunGothic", "UnDotum", "Noto Sans KR"
            );
        }
        return Arrays.asList(
                "Segoe UI", "Helvetica Neue", "Arial", "DejaVu Sans", "Liberation Sans", "Noto Sans", "Cantarell",
                "Ubuntu", "FreeSans"
        );
    }

    /**
     * A short text of the language of the locale, a font has to contain every character of it, otherwise it
     * cannot render the language.
     */
    public static String probeText(Locale locale) {
        String language = locale.getLanguage();
        if ("zh".equals(language)) {
            return "中发门见";
        }
        if ("ja".equals(language)) {
            return "あ漢";
        }
        if ("ko".equals(language)) {
            return "한글";
        }
        return "A";
    }

    /**
     * Writes a font that is read from a stream to a temporary file, which is removed when the app exits.
     * <p>
     * A font of the binding is added by file, the memory font of the binding keeps a pointer to a buffer of
     * the byte array that is released after the call, so a merged font would read garbage.
     */
    public static File temporaryFont(InputStream input, String suffix) throws IOException {
        Path path = Files.createTempFile("imgui-font-", suffix);
        File file = path.toFile();
        file.deleteOnExit();
        try (InputStream in = input; OutputStream out = Files.newOutputStream(path)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }
        return file;
    }

    /**
     * Merges a font of the system that can render the language of the request, so the bundled font does not
     * have to contain every script. Returns the font of the system when the bundled font is not available.
     */
    private static ImFont addSystemFont(ImFontAtlas atlas, Request request, boolean merge) {
        Locale locale = request.getLocale();
        String probe = probeText(locale);

        for (String name : systemFontNames(locale)) {
            for (SystemFonts.FontFile fontFile : SystemFonts.findFontFiles(name)) {
                if (!SystemFonts.supports(fontFile, probe)) {
                    continue;
                }
                try {
                    MERGED_CONFIG.setMergeMode(merge);
                    MERGED_CONFIG.setFontNo(fontFile.getFaceIndex());
                    // The system font is the one that carries every character of the ranges and most of them
                    // are wide, they have no use for subpixel positioning, so the atlas halves.
                    MERGED_CONFIG.setOversampleH(1);
                    ImFont font = atlas.addFontFromFileTTF(
                            fontFile.getFile().getAbsolutePath(), request.getSize(), MERGED_CONFIG
                    );
                    if (font != null) {
                        System.out.println(
                                request.getTag() + ": " + (merge ? "merged" : "added") + " the system font " + fontFile
                        );
                        return font;
                    }
                } catch (Throwable e) {
                    System.err.println(
                            request.getTag() + ": unable to load the system font " + fontFile.getFile() + ": " + e
                    );
                }
            }
        }

        System.err.println(request.getTag() + ": no system font for " + locale.getLanguage() + " was found");
        return null;
    }
}
