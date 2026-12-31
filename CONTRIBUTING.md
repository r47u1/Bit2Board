# Contributing to Bit2Board

Thank you for your interest in making **Bit2Board** better! We welcome contributions ranging from bug fixes, code optimizations, and documentation improvements to new layout definitions and themes.

Please take a few moments to read through this guide before you begin.

---

## 1. Project Overview & Licensing Model

Bit2Board is maintained by **r47u1** and is a fork of [Kiebord (Borno Community Edition)](https://github.com/JayedAhsan/Kiebord) by Jayed Ahsan Saad / Codepotro.

- The source code of Bit2Board is publicly available and licensed under the **GNU General Public License v3.0 (GPLv3)**.
- The upstream [CLA.md](CLA.md) is retained unchanged for attribution; contributions to this fork are accepted under GPLv3.

---

## 2. Code Purity & Intellectual Property Guidelines

To ensure the safety, integrity, and legality of Bit2Board:

- **100% Original Work:** All contributions must be your original creation.
- **No Decompiled Code:** Do **not** submit code, resources, or algorithms reverse-engineered, extracted, or decompiled from third-party APKs, binaries, or proprietary software.
- **No Copied Code:** Do not copy code snippets from proprietary sources without legally documented authorization.
- **Third-Party Open Source Code:** If your contribution relies on code from permissively licensed open-source projects (e.g., MIT, Apache 2.0, BSD), you must clearly disclose this in your Pull Request description, retain the original author's copyright notices, and include their license text.

---

## 3. Development & Local Setup

### Prerequisites
- **Android Studio** (Ladybug / Koala or newer recommended)
- **JDK 17**
- **Android SDK & NDK** (NDK configured for native engine builds)
- **Rust Toolchain** (with `cargo-ndk` if compiling native dictionary/gesture engines under `native/bit2board-engine`)

### Building the Project
Clone the repository:
```bash
git clone https://github.com/r47u1/Bit2Board.git
cd Bit2Board
```

Build the debug APK:
```bash
./gradlew assembleDebug
```

Run unit tests:
```bash
./gradlew testDebugUnitTest
```

---

## 4. Pull Request Workflow

1. **Fork & Branch:** Create a dedicated feature branch from `main`:
   ```bash
   git checkout -b feature/your-feature-name
   ```
2. **Write Clean Code:** Follow existing architectural patterns (Kotlin, Jetpack Compose, modular Gradle structure). Preserve existing comments and docstrings.
3. **Run Tests:** Ensure all unit tests pass locally before submitting:
   ```bash
   ./gradlew testDebugUnitTest
   ```
4. **Open a Pull Request:**
   - Use a descriptive PR title (e.g. `feat(ime): ...` or `fix(translit): ...`).
   - Fill out the Pull Request template.

Thank you for contributing to Bit2Board!

