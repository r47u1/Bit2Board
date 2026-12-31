# Bit2Board

[![CI Build](https://github.com/r47u1/Bit2Board/actions/workflows/publish.yml/badge.svg?branch=main)](https://github.com/r47u1/Bit2Board/actions/workflows/publish.yml)
[![Latest Release](https://img.shields.io/github/v/release/r47u1/Bit2Board?include_prereleases&label=Latest%20Release)](https://github.com/r47u1/Bit2Board/releases)
[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2024%2B)-blue)](https://developer.android.com)
[![Rust](https://img.shields.io/badge/Engine-Rust%20NDK-orange)](https://www.rust-lang.org)
[![Kotlin](https://img.shields.io/badge/UI-Jetpack%20Compose-purple)](https://developer.android.com/jetpack/compose)
[![License](https://img.shields.io/badge/License-GPL%203.0-green.svg)](https://www.gnu.org/licenses/gpl-3.0)
---
A free, open-source input method editor (IME) for Android built with Jetpack Compose and a native Rust engine.

---
## Overview

Bit2Board is a fork of [Kiebord (Borno Community Edition)](https://github.com/JayedAhsan/Kiebord) by Jayed Ahsan Saad / Codepotro, rebranded and maintained by r47u1. Upstream Kiebord is the result of over 6 years of development on Borno Keyboard, with improved gesture typing, spatial touch modeling, and optimized runtime performance.

The codebase represents an extensive modernization from legacy Java and C++ into modern Kotlin, Jetpack Compose, and a pure Rust core (`bit2board-engine`), with every migration step manually audited, refined, and verified.

---

## Features

Bit2Board comes with the essential features you need for everyday typing, without bloat or complicated configuration menus. Additional capabilities will be implemented gradually.

### Supported Layouts

| Language | Layouts |
|---|---|
| Bangla | Bit2Board Phonetic, Avro Phonetic, Bit2Board Easy, National (BSTI), Probhat, Khipro, Unijoy *(Extension)* |
| English | QWERTY, Bit2Board Math |
| Arabic | Arabic (with dedicated Harakat / diacritics row) |
| Turkish *(Extension)* | Türkçe (Q), Türkçe (Compact), Türkçe (F) |

*Additional languages, layouts, and dictionaries can be installed as `.bit2boardlang` packs via **Settings > Language Extensions** (available through the in-app catalog or sideloaded from device storage). Custom layouts can also be added by placing JSON layout files in `assets/layouts/`.*

### Input & Editing
* **Gesture Typing**: Swipe-to-type support across supported layouts.
* **Next-Word Predictions**: On-device candidate completions and next-word suggestions.
* **Spacebar & Backspace Gestures**: Slide across the spacebar to navigate the cursor; slide left from the backspace key to quickly erase words.
* **Clipboard Manager**: History of copied text with pin/unpin support.
* **Text Editing Panel**: Dedicated directional arrows, text selection handles, copy, cut, paste, undo, and redo.
* **Emoji Picker**: Built-in emoji panel with search (WIP) and category tabs.
* **Voice Typing**: Offline TinyASR dictation (Bangla/English, fully on-device; model downloaded once from Settings > Voice Typing, SHA-256 verified) with fallback to the system voice recognizer.
* **One-Handed Mode & Resizing**: Toggleable left/right one-handed modes and adjustable keyboard height.
* **Haptic Feedback**: Keypress vibration support.
* **Themes**: Bundled color themes and a theme designer.
* **Straightforward Settings**: Clean, uncluttered preference screens without confusing toggles.

---

## Project Structure

```
bit2board/
├── app/                  # Application entry point, onboarding, and settings UI
├── core/
│   ├── common/           # Shared models (KeyDef, KeyType, etc.)
│   ├── data/             # Preferences datastore and layout repositories
│   └── theme/            # Theme models and theme parser
├── feature/
│   └── ime/              # InputMethodService implementation, Compose canvas, and JNI bindings
├── native/
│   └── bit2board-engine/     # Rust native library (spatial model, trie dictionaries, BornoTSF)
└── docs/                 # Layout and theme development specifications
```

---

## Building from Source

### Prerequisites
* Android Studio Ladybug / Meerkat or Android SDK command-line tools
* JDK 17 or 21
* Android SDK Platform 35
* Android NDK `26.2.11394342`
* Rust 1.75+ with `cargo-ndk` (only required if modifying native Rust sources)

### Build Commands

Clone the repository:
```bash
git clone https://github.com/r47u1/Bit2Board.git
cd Bit2Board
```

Build the debug APK:
```bash
./gradlew assembleDebug
```

Build the release APK:
```bash
./gradlew assembleRelease
```

Build the release Android App Bundle (for Google Play):
```bash
./gradlew bundleRelease
```

Binary dictionary assets (`.dict`) are tracked in the repository. To compile the native Rust engine (`bit2board-engine`) into `libbit2board_engine.so`:

```bash
cd native/bit2board-engine
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o ../../feature/ime/src/main/jniLibs build --release
```

---

## Maintainer

* **Maintainer**: [@r47u1](https://github.com/r47u1)
* **Upstream**: [JayedAhsan/Kiebord](https://github.com/JayedAhsan/Kiebord) (Borno Community Edition) by Jayed Ahsan Saad / Codepotro

---

## License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)**. See the `LICENSE` file for the full license text.

Bit2Board is a fork of Kiebord (Borno Community Edition) by Jayed Ahsan Saad / Codepotro and remains under GPL-3.0; the upstream [CLA.md](CLA.md) is retained unchanged for attribution.
