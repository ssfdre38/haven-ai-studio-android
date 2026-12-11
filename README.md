# Haven AI Studio for Android

**The official native Android companion for [Haven AI Suite](https://haven.barrersoftware.com/) (`haven-server-cs` v2.0.4+ · `haven-cpp` · `haven-diffusion` · 64-Bit HMB).**

Built in 100% native **Kotlin + Jetpack Compose** (Material 3 Dark Obsidian UI). Control your entire sovereign, local-first AI workstation straight from your phone over LAN, Wi-Fi, or Tailscale — zero cloud lock-in, zero telemetry, zero subscriptions.

> **Replaces Pocket Ash**: Pocket Ash has been officially retired. **Haven AI Studio** is the clean-slate successor built specifically for the unified Haven AI Suite control plane, 1-Click Sovereign Model Hub, Haven Diffusion Studio, 64-Bit HMB Memory Vault, and customizable Companion Soul.

---

## Features

| Tab | Capabilities |
|---|---|
| **Connect** | 6-character mobile pairing code (`/api/auth/mobile/pair/confirm`), Direct Sign In, First-Run Admin Registration (`/api/auth/register`), No-Auth LAN detection, and quick Emulator/LAN/Tailscale presets. |
| **Chat** | Live SSE token streaming (`/v1/chat/completions`), Android Photo Picker for multimodal **SigLIP Vision** (`haven-cpp`), inline `/imagine <prompt>` local PNG rendering with 1-tap Save to Photos, live model switcher, and dynamic companion identity. |
| **Studio** | Full **Haven Diffusion** local image studio — checkpoint & LoRA selectors, resolution presets (`512×512` to `1024×1024`), steps & LoRA weight sliders, live Base64 PNG preview, Save to Android `Pictures/HavenAIStudio`, and authenticated recent gallery strip. |
| **Models** | Remote **1-Click Sovereign Model Hub** — live host hardware telemetry (RAM, CPU cores, CUDA, free disk GB), **1-Click Starter Pack**, live auto-polling download progress (`MB/s`, ETA, Cancel), all 19 verified Barrer Software models (Gemma 4.5 Turbo, Ava 4.5 Vision, DreamShaper 8 LCM, LoRAs), hot-load into `haven-cpp`, safe local delete, and custom Hugging Face URL puller. |
| **Memory** | Direct read/write interface to your shared **64-Bit Hierarchical Memory Buffer (`.hmb`)** vault — live anchor count & binary footprint, semantic search, category-colored cards (`CORE_IDENTITY`, `EPISODIC`, `SEMANTIC`, `EMOTIONAL`), and instant anchor commit dialog. |
| **Stack** | Live 3-daemon full-stack health (`haven-cpp`, `haven-diffusion`, `64-bit HMB`) plus the live **Companion Identity & Soul Editor** (`PUT /api/companion` synced to `personality/soul.json`, with *Haven*, *Forge*, *Nova*, and *Sage* starter presets). |

---

## Download & Install

1. Install **Haven AI Suite** on your Windows or Linux machine from [haven.barrersoftware.com](https://haven.barrersoftware.com/).
2. Download the latest signed **`HavenAIStudio-v1.0.0.apk`** from [GitHub Releases](https://github.com/ssfdre38/haven-ai-studio-android/releases/latest).
3. Install the APK on Android 8.0+ (API 26+), enter your Haven Server URL (e.g. `http://192.168.1.100:18799` or your Tailscale IP), and pair using a 6-character code or your Haven account.

---

## Building From Source

Requires Android SDK 36 and JDK 21:

```bash
./gradlew assembleDebug
```

To build a signed release APK, add a local `keystore.properties` (gitignored) with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`, then run:

```bash
./gradlew assembleRelease
```

---

## License

Dual-licensed by **Barrer Software**:

- **Open Source**: [GNU Affero General Public License v3.0 (AGPLv3)](LICENSE)
- **Commercial**: [COMMERCIAL_LICENSE.md](COMMERCIAL_LICENSE.md)
- **Commercial Resell / White-Label**: [RESELL_COMMERCIAL_LICENSE.md](RESELL_COMMERCIAL_LICENSE.md)
