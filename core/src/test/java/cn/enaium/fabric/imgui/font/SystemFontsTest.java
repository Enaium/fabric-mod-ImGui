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

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The fonts of the system, found by the name of their family and checked against the characters of a
 * text, so a font that cannot render the text is never picked.
 *
 * @author Enaium
 */
class SystemFontsTest {

    /**
     * The first font of the language of the locale, in the order the names are tried.
     */
    private static SystemFonts.FontFile firstFont(Locale locale, String text) {
        for (String name : ImGuiFonts.systemFontNames(locale)) {
            for (SystemFonts.FontFile font : SystemFonts.findFontFiles(name)) {
                if (SystemFonts.supports(font, text)) {
                    return font;
                }
            }
        }
        return null;
    }

    /**
     * Whether a font that can render a chinese text is installed, independent of {@link SystemFonts}, so
     * the test is skipped on a system without one instead of failing.
     */
    private static boolean hasChineseFontInstalled() {
        for (File directory : SystemFonts.fontDirectories()) {
            if (hasChineseFontInstalled(directory)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasChineseFontInstalled(File directory) {
        File[] files = directory.listFiles();
        if (files == null) {
            return false;
        }
        for (File file : files) {
            if (file.isDirectory() && hasChineseFontInstalled(file)) {
                return true;
            }
            String name = file.getName().toLowerCase(Locale.ROOT).replace(" ", "").replace("-", "").replace("_", "");
            if (name.endsWith(".ttf") || name.endsWith(".ttc") || name.endsWith(".otf") || name.endsWith(".otc")) {
                if (name.contains("cjk") || name.contains("wenquanyi") || name.contains("wqy")
                        || name.contains("droidsansfallback") || name.contains("notosanssc")
                        || name.contains("sourcehansans") || name.contains("pingfang") || name.contains("songti")
                        || name.contains("msyh") || name.contains("simsun") || name.contains("simhei")) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void noSuchFamilyIsNotFound() {
        assertTrue(SystemFonts.findFontFiles("imgui-no-such-font-family").isEmpty());
    }

    @Test
    void theDirectoriesOfTheSystemAreSearched() {
        List<File> directories = SystemFonts.fontDirectories();
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        if (os.contains("mac")) {
            assertTrue(
                    directories.contains(new File("/System/Library/Fonts/Supplemental")),
                    "the supplemental directory of macOS is not searched"
            );
        } else if (os.contains("win")) {
            assertTrue(directories.contains(new File("C:\\Windows\\Fonts")));
        } else {
            assertTrue(
                    directories.contains(new File("/usr/share/fonts")),
                    "the font directory of the system is not searched"
            );
        }
    }

    @Test
    void aFontOfTheLanguageOfTheSystemIsFound() {
        Locale locale = Locale.getDefault();
        String probe = ImGuiFonts.probeText(locale);

        SystemFonts.FontFile font = firstFont(locale, probe);

        assertNotNull(font, "no font of " + locale.getLanguage() + " was found");
        assertTrue(SystemFonts.supports(font, probe), "the font " + font + " cannot render " + probe);
        System.out.println(locale.getLanguage() + ": " + font);
    }

    @Test
    void aChineseFontIsFound() {
        Assumptions.assumeTrue(hasChineseFontInstalled(), "no chinese font is installed");

        Locale locale = Locale.forLanguageTag("zh-CN");
        String text = ImGuiFonts.probeText(locale) + "鹃诡疣";

        SystemFonts.FontFile font = firstFont(locale, text);

        assertNotNull(font, "the chinese font that is installed was not found");
        assertTrue(SystemFonts.supports(font, text));
        System.out.println("zh: " + font);
    }

    @Test
    void theFaceOfTheFamilyIsPickedFromACollection() {
        Assumptions.assumeTrue(hasChineseFontInstalled(), "no chinese font is installed");

        // a collection holds several faces, the one that is picked has to be the face of the requested
        // family; these characters are the simplified ones, a traditional or a japanese face lacks them
        String simplified = "发门见鹃诡疣";

        List<String> installed = new ArrayList<String>();
        for (String family : new String[]{"Songti SC", "PingFang SC", "Noto Sans CJK SC"}) {
            if (!SystemFonts.findFontFiles(family).isEmpty()) {
                installed.add(family);
            }
        }
        Assumptions.assumeFalse(installed.isEmpty(), "no collection with a chinese family is installed");

        for (String family : installed) {
            SystemFonts.FontFile font = SystemFonts.findFontFiles(family).get(0);
            assertNotNull(font.getFamily(), "the family of the face of " + font.getFile() + " was not read");
            assertTrue(
                    SystemFonts.supports(font, simplified),
                    "the face " + font + " that was picked for " + family + " cannot render " + simplified
            );
        }
    }

    @Test
    void theSameFontIsFoundOnEveryCall() {
        Assumptions.assumeTrue(hasChineseFontInstalled(), "no chinese font is installed");

        // the faces are cached by their directory, the found files have to stay the same
        String found = null;
        for (String name : ImGuiFonts.systemFontNames(Locale.forLanguageTag("zh-CN"))) {
            if (!SystemFonts.findFontFiles(name).isEmpty()) {
                found = name;
                break;
            }
        }

        Assumptions.assumeTrue(found != null, "the chinese font that is installed was not found");

        assertEquals(SystemFonts.findFontFiles(found), SystemFonts.findFontFiles(found));
    }
}
