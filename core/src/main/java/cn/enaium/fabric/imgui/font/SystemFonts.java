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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The fonts of the system, found by the name of their family, so a text is only drawn with a font that
 * really has every character of it.
 * <p>
 * A font file is read directly, both single fonts and collections (`ttc`) are supported, the tables
 * needed to name the faces and to look a character up in the `cmap` are parsed here, no other library is
 * needed.
 *
 * @author Enaium
 */
public final class SystemFonts {
    private static final List<String> EXTENSIONS = Arrays.asList("ttf", "ttc", "otf", "otc");

    private static final Map<String, List<FontFile>> CACHE = new ConcurrentHashMap<String, List<FontFile>>();

    /**
     * The faces of the font files that were read, a collection holds several faces and is read once, so
     * that a lookup for a second family does not read the file again.
     */
    private static final Map<File, List<FontFile>> FACES = new ConcurrentHashMap<File, List<FontFile>>();

    private SystemFonts() {
    }

    /**
     * A font file and the face to use inside it, several faces share a file in a collection.
     */
    public static final class FontFile {
        private final File file;
        private final int faceIndex;
        private final String family;
        private final String instance;

        public FontFile(File file, int faceIndex, String family) {
            this(file, faceIndex, family, null);
        }

        public FontFile(File file, int faceIndex, String family, String instance) {
            this.file = file;
            this.faceIndex = faceIndex;
            this.family = family;
            this.instance = instance;
        }

        public File getFile() {
            return file;
        }

        public int getFaceIndex() {
            return faceIndex;
        }

        public String getFamily() {
            return family;
        }

        /**
         * The named instance of a variable font that was picked, `null` for the default instance.
         */
        public String getInstance() {
            return instance;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof FontFile)) {
                return false;
            }
            FontFile other = (FontFile) o;
            return faceIndex == other.faceIndex && file.equals(other.file);
        }

        @Override
        public int hashCode() {
            return 31 * file.hashCode() + faceIndex;
        }

        @Override
        public String toString() {
            return file + " (face " + (faceIndex & 0xFFFF) + (family == null ? "" : ", " + family)
                    + (instance == null ? "" : ", " + instance) + ")";
        }
    }

    /**
     * Every font of the system that matches the family name, in the order of the font directories with the
     * regular faces of a family first, the result is kept, so the same font is picked on every call.
     */
    public static List<FontFile> findFontFiles(String family) {
        List<FontFile> cached = CACHE.get(family);
        if (cached != null) {
            return cached;
        }

        List<FontFile> result = new ArrayList<FontFile>();
        for (File directory : fontDirectories()) {
            collect(directory, family, result);
        }
        // a family is often a file of every weight, the regular one is tried before the other weights, the
        // order within the weights is kept
        Collections.sort(result, new Comparator<FontFile>() {
            @Override
            public int compare(FontFile a, FontFile b) {
                return weight(b) - weight(a);
            }

            private int weight(FontFile font) {
                String file = normalize(font.getFile().getName());
                String face = font.getFamily() == null ? "" : normalize(font.getFamily());
                String instance = font.getInstance() == null ? "" : normalize(font.getInstance());
                return file.contains("regular") || face.contains("regular") || instance.contains("regular") ? 1 : 0;
            }
        });
        List<FontFile> fonts = Collections.unmodifiableList(result);
        CACHE.put(family, fonts);
        return fonts;
    }

    /**
     * Whether the face really contains every character of the text, so a font that cannot render the text
     * is never used.
     */
    public static boolean supports(FontFile fontFile, CharSequence text) {
        try {
            FontData data = new FontData(Files.readAllBytes(fontFile.getFile().toPath()));
            int offset = data.faceOffset(fontFile.getFaceIndex());
            for (int index = 0; index < text.length(); index++) {
                if (!data.hasGlyph(offset, text.charAt(index))) {
                    return false;
                }
            }
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * The directories the fonts of the system are looked in, for the system this runs on.
     */
    public static List<File> fontDirectories() {
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home");

        if (os.contains("win")) {
            return Arrays.asList(
                    new File("C:\\Windows\\Fonts"),
                    new File(home, "AppData/Local/Microsoft/Windows/Fonts")
            );
        }
        if (os.contains("mac")) {
            return Arrays.asList(
                    new File("/System/Library/Fonts"),
                    new File("/System/Library/Fonts/Supplemental"),
                    new File("/Library/Fonts"),
                    new File(home, "Library/Fonts")
            );
        }
        return Arrays.asList(
                new File("/usr/share/fonts"),
                new File("/usr/local/share/fonts"),
                new File(home, ".fonts"),
                new File(home, ".local/share/fonts")
        );
    }

    private static void collect(File directory, String family, List<FontFile> result) {
        if (!directory.isDirectory()) {
            return;
        }
        File[] files = directory.listFiles();
        if (files == null) {
            return;
        }
        // Sorted, so that the same font is picked on every start.
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().toLowerCase(Locale.ROOT).compareTo(b.getName().toLowerCase(Locale.ROOT));
            }
        });
        for (File file : files) {
            if (file.isDirectory()) {
                collect(file, family, result);
            } else if (!EXTENSIONS.contains(extension(file))) {
                continue;
            } else if (isMatch(file.getName(), family) || hasFace(file, family)) {
                FontFile face = face(file, family);
                if (face != null) {
                    result.add(face);
                }
            }
        }
    }

    /**
     * Whether a face of the file is named after the family. The name of the file of a collection does not
     * have to be, `NotoSansCJK-VF.otf.ttc` for example holds the `Noto Sans CJK SC` face, so a collection
     * is read when its name does not match, a single font is named after its family closely enough.
     */
    private static boolean hasFace(File file, String family) {
        String extension = extension(file);
        if (!"ttc".equals(extension) && !"otc".equals(extension)) {
            return false;
        }
        for (FontFile face : faces(file)) {
            if (isMatch(face.getFamily(), family)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The face of the file that matches the family name, or the first one, several faces share a file in a
     * collection.
     */
    private static FontFile face(File file, String family) {
        List<FontFile> faces = faces(file);
        FontFile first = null;
        for (FontFile face : faces) {
            if (!isMatch(face.getFamily(), family)) {
                continue;
            }
            if (first == null) {
                first = face;
            }
            // a collection holds a face of every weight, text is read in the regular one
            if (normalize(face.getFamily()).contains("regular")) {
                return face;
            }
        }
        if (first != null) {
            return first;
        }
        return faces.isEmpty() ? null : faces.get(0);
    }

    /**
     * The faces of the file, read once and kept.
     */
    private static List<FontFile> faces(File file) {
        List<FontFile> cached = FACES.get(file);
        if (cached != null) {
            return cached;
        }

        List<FontFile> faces = new ArrayList<FontFile>();
        try {
            FontData data = new FontData(Files.readAllBytes(file.toPath()));
            int[] offsets = data.faceOffsets();
            for (int i = 0; i < offsets.length; i++) {
                faces.add(data.face(file, i, offsets[i]));
            }
        } catch (Throwable e) {
            // a file that cannot be read is no font
        }
        List<FontFile> result = Collections.unmodifiableList(faces);
        FACES.put(file, result);
        return result;
    }

    private static boolean isMatch(String a, String b) {
        String left = normalize(a);
        String right = normalize(b);
        return left.equals(right) || left.contains(right) || right.contains(left);
    }

    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT)
                .replace(" ", "")
                .replace("-", "")
                .replace("_", "");
    }

    private static String extension(File file) {
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * Reads the tables of a font file, both single fonts and collections are supported.
     */
    private static final class FontData {
        private final byte[] data;

        private FontData(byte[] data) {
            this.data = data;
        }

        private int[] faceOffsets() {
            if (data.length < 12 || !"ttcf".equals(tag(0))) {
                return new int[]{0};
            }
            int count = Math.max(1, Math.min(64, u32(8)));
            List<Integer> offsets = new ArrayList<Integer>(count);
            for (int i = 0; i < count; i++) {
                int offset = u32(12 + i * 4);
                if (offset >= 0 && offset < data.length) {
                    offsets.add(offset);
                }
            }
            int[] result = new int[offsets.size()];
            for (int i = 0; i < result.length; i++) {
                result[i] = offsets.get(i);
            }
            return result;
        }

        private int faceOffset(int index) {
            int[] offsets = faceOffsets();
            int face = index & 0xFFFF;
            if (face >= 0 && face < offsets.length) {
                return offsets[face];
            }
            return offsets.length == 0 ? 0 : offsets[0];
        }

        private String faceName(int offset) {
            String name = name(offset, 6);
            return name != null ? name : name(offset, 1);
        }

        private String name(int offset, int nameId) {
            Integer name = table(offset, "name");
            if (name == null) {
                return null;
            }
            int count = u16(name + 2);
            int storage = name + u16(name + 4);
            for (int i = 0; i < count; i++) {
                int record = name + 6 + i * 12;
                if (u16(record + 6) != nameId) {
                    continue;
                }
                String text = readName(storage + u16(record + 10), u16(record + 8), u16(record));
                if (text != null) {
                    return text;
                }
            }
            return null;
        }

        /**
         * The face of a collection and the regular named instance of it, a variable font like
         * `NotoSansCJK-VF.ttc` starts at `Thin`, so the default instance is not the one text is read in.
         * FreeType takes the instance in the high bits of the face index and numbers them from one, zero
         * keeps the default instance.
         */
        private FontFile face(File file, int ordinal, int offset) {
            Integer fvar = table(offset, "fvar");
            int instances = fvar == null ? 0 : u16(fvar + 12);
            int size = fvar == null ? 0 : u16(fvar + 14);
            int instance = 0;
            String instanceName = null;
            for (int i = 0; i < instances && size >= 4; i++) {
                String name = name(offset, u16(fvar + 16 + i * size));
                if (name != null && normalize(name).equals("regular")) {
                    instance = i + 1;
                    instanceName = name;
                    break;
                }
            }
            return new FontFile(
                    file, instance == 0 ? ordinal : (instance << 16) | ordinal, faceName(offset), instanceName
            );
        }

        private boolean hasGlyph(int offset, int codepoint) {
            Integer cmap = table(offset, "cmap");
            if (cmap == null) {
                return false;
            }
            int count = u16(cmap + 2);
            for (int i = 0; i < count; i++) {
                int subtable = cmap + u32(cmap + 4 + i * 8 + 4);
                int format = u16(subtable);
                if (format == 4 && hasGlyphFormat4(subtable, codepoint)) {
                    return true;
                }
                if (format == 12 && hasGlyphFormat12(subtable, codepoint)) {
                    return true;
                }
            }
            return false;
        }

        private boolean hasGlyphFormat4(int subtable, int codepoint) {
            if (codepoint > 0xFFFF) {
                return false;
            }
            int segments = u16(subtable + 6) / 2;
            int end = subtable + 14;
            int start = end + segments * 2 + 2;
            int delta = start + segments * 2;
            int range = delta + segments * 2;
            for (int i = 0; i < segments; i++) {
                if (codepoint > u16(end + i * 2) || codepoint < u16(start + i * 2)) {
                    continue;
                }
                int idDelta = u16(delta + i * 2);
                int idRangeOffset = u16(range + i * 2);
                if (idRangeOffset == 0) {
                    return ((codepoint + idDelta) & 0xFFFF) != 0;
                }
                int glyph = u16(range + i * 2 + idRangeOffset + (codepoint - u16(start + i * 2)) * 2);
                return glyph != 0 && ((glyph + idDelta) & 0xFFFF) != 0;
            }
            return false;
        }

        private boolean hasGlyphFormat12(int subtable, int codepoint) {
            int groups = u32(subtable + 12);
            int low = 0;
            int high = groups - 1;
            while (low <= high) {
                int middle = (low + high) / 2;
                int group = subtable + 16 + middle * 12;
                int start = u32(group);
                int end = u32(group + 4);
                if (codepoint < start) {
                    high = middle - 1;
                } else if (codepoint > end) {
                    low = middle + 1;
                } else {
                    return u32(group + 8) + (codepoint - start) != 0;
                }
            }
            return false;
        }

        private Integer table(int offset, String tag) {
            int tables = u16(offset + 4);
            for (int i = 0; i < tables; i++) {
                int record = offset + 12 + i * 16;
                if (tag(record).equals(tag)) {
                    return u32(record + 8);
                }
            }
            return null;
        }

        private String readName(int offset, int length, int platform) {
            if (offset < 0 || length <= 0 || offset + length > data.length) {
                return null;
            }
            String text = new String(data, offset, length, platform == 1
                    ? java.nio.charset.Charset.forName("ISO-8859-1")
                    : java.nio.charset.Charset.forName("UTF-16BE"));
            text = text.replace("\u0000", "").trim();
            return text.isEmpty() ? null : text;
        }

        private String tag(int offset) {
            if (offset < 0 || offset + 4 > data.length) {
                return "";
            }
            return new String(data, offset, 4, java.nio.charset.Charset.forName("ISO-8859-1"));
        }

        private int u16(int offset) {
            if (offset < 0 || offset + 2 > data.length) {
                return 0;
            }
            return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
        }

        private int u32(int offset) {
            if (offset < 0 || offset + 4 > data.length) {
                return 0;
            }
            return (u16(offset) << 16) | u16(offset + 2);
        }
    }
}
