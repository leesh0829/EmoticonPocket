# Packs and keyboard search implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans for native work; independent storage/settings and cursor domains are delegated under dispatching-parallel-agents.

**Goal:** Add pack-based sticker browsing and local full-height keyboard search, icon controls, and boundary-aware arrows.
**Architecture:** Native Java views. Pack metadata uses SharedPreferences alongside original StickerStore files. Search stays inside KeyboardPanel and intercepts typing locally, so the host InputConnection remains attached.
**Tech Stack:** Java 17, Android SDK 35, Gradle wrapper, JUnit/Robolectric.
**Spec:** docs/superpowers/specs/2026-12-08-packs-search-design.md

## Global constraints
- WSL native commands only. Do not execute Windows binaries or depend on GUI/emulator.
- No dependencies or additional permissions. Preserve existing stickers and macros.
- No haptics, auto-send, or mutation of chat text while searching.
- One coordinated relevant validation command after each implementation batch; no parallel Gradle processes.

## Review focus
- Legacy files appear without reimport, deleted representatives fall back to a surviving member.
- Search Korean composition/backspace and macros never reach the external editor.
- Arrow boundaries work with empty lines, Unicode, and wrapped lines.
- Expansion, Back, hide and session reset restore normal IME height.
- Filtered image taps target the displayed item, and keyboard image cells show no titles.

### Task 1: Pack metadata and app management
- [x] Add tests for legacy membership, independent pack persistence, rename/search, move/delete and representative fallback.
- [x] Create StickerPackStore with Pack(id,title,coverFile), listPacks(List<Sticker>), members(String,List<Sticker>), packFor(String), create(String), rename(String,String), assign(String,List<String>), setCover(String,String), deletePack(String). Default id DEFAULT="default".
- [x] Add StickerStore.rename(Sticker,String) and MainActivity management controls, including multi-item membership selection.
- [x] Validate through coordinated Gradle suite.

### Task 2: Cursor boundary navigation
- [x] Add pure and Android editor regressions for boundary-aware up/down, including wrapped lines.
- [x] Add SMART_UP/SMART_DOWN directions and service logic, preserving existing directions for cursor pad.
- [x] Validate through coordinated Gradle suite.

### Task 3: IME browsing, search and icons
- [x] Add integration regressions for icon descriptions, pack tabs, image-only grid, isolated Korean search, result selection and collapse.
- [x] Add pack strip and 3-column image adapter; replace textual clipboard controls with icon buttons.
- [x] Expand IME search with handle, local search model, group/image results, and existing bottom keyboard. Route all query editing locally; no external commit, macro, Enter, cursor action while searching.
- [x] Connect back/IME insets and close on lifecycle changes.
- [x] Run ./gradlew :app:testDebugUnitTest :app:assembleDebug, resolve failures, record results and copy versioned 0.6 APK.

Validation: 88 tests, zero failures/errors/skips; APK build passed in WSL. See docs/validation-0.6.txt.
