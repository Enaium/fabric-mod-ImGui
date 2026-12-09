# 1.3.0

## 🆕 Features

- A font api: `ImGuiFonts` builds the font of a screen, the bundled font with the font of the system
  merged into it, and loads every character the screen can show into the atlas before the first frame.
  The atlas is locked while a frame is drawn and the backends of the binding cannot update its texture,
  so a character that is not in it is drawn as the fallback `?`. The characters of the names the screens
  register are part of what is loaded, so the names the game shows are drawn.
- `SystemFonts` finds the font of the language of the system in the font directories of the system, by
  the name of the family of the faces, and picks the face of a collection, and the regular named instance
  of a variable font, that carries every character of a probe text: a font that cannot render the
  language of the system is never used.

## 🐛 Bug fixes

- Find the fonts of a Linux system: the file of a collection is not named after the family, the font of
  `NotoSansCJK-VF.ttc` for example is `Noto Sans CJK SC`, so the faces of a collection are read when the
  name of the file does not match, and the regular face of a family is tried before the other weights.

# 1.2.1

* The SDL text input is started and stopped with the focus of a text field. Without it an interface
  only receives the keys (deleting for example) but never a typed character on the Minecraft
  versions that use SDL for their window (26.3, 26.4).

## 🆕 Features

- Texture support
