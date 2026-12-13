
# Sonance 🎵

A modern Android music player built with Kotlin and Jetpack Compose.

Sonance is an experimental music player project focused on bringing music discovery, playback, personalization, and intelligent playlist experiences together in one app.

## ✨ Features

- 🎧 Music playback powered by Android Media3
- 🔎 Music search and discovery
- 📚 Personal music library and offline library
- 🎶 Lyrics support
- 📋 Playlist creation and management
- 🔄 Spotify playlist import and track matching
- 🤖 AI-powered playlist generation (optional backend)
- 🎬 Video player
- 🔔 Playback notifications
- 🎨 Customizable themes and accent colors
- ✂️ Ringtone editor
- 💿 Sound Capsule

> **Note:** Sonance is currently under active development. Features may be incomplete, experimental, or subject to change.

## 🛠️ Tech Stack

- Kotlin
- Jetpack Compose
- Material 3
- AndroidX
- Android Media3
- Kotlin Coroutines
- OkHttp
- Node.js (optional backend)

## 📱 Requirements

- Android 9.0 or newer (API 28+)
- Java 17
- Android SDK

## 🚀 Getting Started

Clone the repository:

```bash
git clone https://github.com/mohitglitch/Sonance-.git
```

Open the project in Android Studio and allow Gradle to sync.

## ⚙️ Optional Backend

Sonance includes an optional Node.js backend.

For setup instructions and environment configuration, see:

`backend/README.md`

Keep API keys, secrets, and environment files private. Never commit them to GitHub.

## 🗺️ Roadmap

- Improve playback stability
- Refine the user interface
- Expand music discovery
- Improve playlist management
- Continue developing AI-powered features

## 👨‍💻 Author

**Mohit Wadhwani**

GitHub: [@mohitglitch](https://github.com/mohitglitch)

## 📄 License

This project is licensed under the Unlicense. See the `LICENSE` file for details.

Sonance 🎧

Your music. Your atmosphere. Your Sonance.

Sonance is an Android music player project built with Kotlin and Jetpack Compose, designed to bring music discovery, playback, playlists, lyrics, and personalization together in one modern experience.

«Project status: Active development · Experimental»

---

✨ Features

- 🎵 Music Discovery — Search and discover music.
- ▶️ Audio Playback — Playback powered by Android Media3.
- 📚 Personal Library — Organize playlists and music.
- 🎼 Lyrics — Lyrics integration.
- 🤖 AI Playlist Maker — AI-powered playlist generation through an optional backend.
- 🔄 Playlist Import — Spotify playlist import and track matching.
- 📥 Offline Library — Local audio management.
- 🎬 Video Player — Video playback experience.
- 🎨 Personalization — Customizable appearance and settings.
- 🔔 Playback Notifications — Media controls and notifications.
- ✂️ Ringtone Editor — Audio trimming workflow.
- 🎧 Sound Capsule — A dedicated music experience.

Features are under development. Availability and reliability may vary between builds.

---

🛠️ Tech Stack

Technology| Purpose
Kotlin| Programming language
Jetpack Compose| UI framework
Material 3| UI components
AndroidX| Android libraries
Media3 / ExoPlayer| Audio and video playback
NewPipeExtractor| Music discovery integration
OkHttp| Network requests
Kotlin Coroutines| Asynchronous operations
Node.js| Optional backend

---

📱 Requirements

- Android 9.0 (API 28) or newer
- Java 17 for development
- Android SDK 36

Application ID: "com.pocketdev.sonance2"

---

🚀 Getting Started

Clone the repository

git clone https://github.com/mohitglitch/Sonance-.git

Open the project in Android Studio and allow Gradle to sync.

Build the APK

In Android Studio:

"Build → Build Bundle(s) / APK(s) → Build APK(s)"

---

🤖 Optional Backend

Sonance includes a Node.js backend for AI playlist generation and Spotify playlist importing.

Supported AI providers

- Google Gemini
- OpenAI and compatible providers
- Local Ollama

Configuration

Set your credentials as server-side environment variables:

PORT=8787
AI_PROVIDER=gemini
GEMINI_API_KEY=your_api_key

For Spotify integration:

SPOTIFY_CLIENT_ID=your_client_id
SPOTIFY_CLIENT_SECRET=your_client_secret

Never commit API keys or private credentials.

Start the backend

node backend/server.mjs

Run backend tests

node --test backend/test_backend.mjs

See "backend/README.md" (backend/README.md) for more details.

---

📸 Screenshots

Screenshots will be added as the application UI is finalized.

---

📦 Downloads

APK releases will be published through GitHub Releases when stable builds are available.

"Download Sonance Releases" (https://github.com/mohitglitch/Sonance-/releases)

---

🔐 Security

- Never commit API keys or private credentials.
- Keep backend secrets on the server.
- Never distribute private signing keystores.
- Use HTTPS for production backend connections.

---

🗺️ Roadmap

- [ ] Complete core playback testing
- [ ] Improve music discovery and search
- [ ] Refine playlist import and matching
- [ ] Improve lyrics integration
- [ ] Test AI playlist generation
- [ ] Polish the Now Playing experience
- [ ] Add application screenshots
- [ ] Publish the first stable APK release

---

👨‍💻 Author

Mohit Wadhwani

GitHub: "@mohitglitch" (https://github.com/mohitglitch)

---

📄 License

Distributed under the Unlicense. See "LICENSE" (LICENSE) for details.

---

<p align="center">
  Made with ❤️ and a lot of music.
  <br/>
  <strong>Sonance</strong>
</p>
>>>>>>> 2007a7d059f1fbc96c3623fa333124c4cbc5453f
