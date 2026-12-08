# Theme studio and original icons

Implement the user's detailed Theme Park reference workflow in existing native Android Java app. Today’s ten Theme Park screenshots (100210–100330, 2026-12-08) inspected directly; no screenshot/photo contents copied into project.

- Replace platform emoji/text pictograms with original 24-unit stroke vector drawings. Same icon geometry, stroke, tint on every Android font/theme. Keep accessible Korean action descriptions and full key hit areas.
- App theme editor: live keyboard preview above, editable dashed circular hotspots for background/key/function fill, ordinary/function labels, toolbar fill/icons, popup fill/text, pressed fill, and border. Bottom sheet has color and keycap-style tabs. First color circle opens seed color picker; horizontal recommendations derive coordinated palettes from seed; presets remain accessible.
- Color picker supports hue/saturation/value, opacity and hex entry with immediate draft preview. Each hotspot can set its role or reset that role to seed/preset-derived value.
- Keycap styles: flat, rounded, raised, outline, pill, heart and cat (original line decorations, not copied assets). Appearance only: touch geometry stays unchanged.
- Wallpaper button uses Android document picker, crop screen with a fixed keyboard-aspect viewport, drag/pinch and zoom control/reset. Copy cropped image privately, preserve draft isolation until explicit theme Save. Cancel leaves active theme unchanged. Clear removes wallpaper from draft, not original gallery image.
- Same theme render helpers used by preview and actual keyboard: toolbar/function label/popup colors, key styles, wallpaper. Current five presets and all macro/sticker/clipboard data survive upgrades.
- Theme state migrates from keyboard_settings.theme; custom save explicit, editor back cancels. No new dependencies, network, permissions, vibration, or emulator. Native WSL build/test only.
- Existing user authorization covers implementation; no extra design approval gate. Original code-native icons/styles fit existing native UI better than external bitmap assets.

User steering: save multiple named themes. Last Save opens a name dialog. A saved profile can be updated in place or saved as an independent copy; gallery permits activation/edit/deletion. Preserve palette baseline for per-role reset after reopening.
