# Sonance

A modern Android music player built with Kotlin and Jetpack Compose.

Sonance brings music discovery, playback, radio, and library management together in a clean, immersive listening experience.

## Screenshots

<p align="center">
  <img src="screenshots/home.jpg" width="24%" alt="Sonance Home" />
  <img src="screenshots/radio.jpg" width="24%" alt="Sonance Radio" />
  <img src="screenshots/search.jpg" width="24%" alt="Sonance Search" />
  <img src="screenshots/library.jpg" width="24%" alt="Sonance Library" />
</p>

## Features

- Music playback powered by Android Media3
- Music discovery and search
- Radio and music recommendations
- Personal music library and playlists
- Lyrics integration
- Spotify playlist importing
- Offline audio management
- Sound Capsule
- Ringtone editor
- Custom themes, accent colours and playback controls

## Design

Sonance features a dark visual language, immersive artwork, translucent surfaces and carefully designed playback interactions.

The interface focuses on making music discovery and everyday listening feel seamless.

## Technology

- Kotlin
- Jetpack Compose
- Material 3
- Android Media3 / ExoPlayer
- NewPipeExtractor
- Kotlin Coroutines
- OkHttp
- Node.js (Spotify integration backend)

## Requirements

- Android 9.0 or newer (API 28+)
- Android Studio
- JDK 17
- Android SDK 36

Application ID: `com.pocketdev.sonance2`

## Build

Clone the repository:

```bash
git clone https://github.com/mohitglitch/Sonance-.git
```

Open the project in Android Studio, sync Gradle and build the debug APK.

## Spotify Integration

Sonance includes Spotify playlist importing and personal account connection support.

The optional backend can provide public playlist importing through Spotify API credentials. Personal account connection uses Spotify OAuth 2.0 PKCE.

See [backend/README.md](backend/README.md) for backend configuration.

Keep API credentials and secrets out of the repository.

## Project Status

Sonance is an independently developed project. Features and integrations are subject to ongoing development.

## Credits

Developed by Mohit Wadhwani, with assistance from Gemini Hydrogen during parts of development.

## Support

If you enjoy Sonance, consider starring the repository.

- GitHub: [@mohitglitch](https://github.com/mohitglitch)
- Buy me a coffee: [buymeacoffee.com/mohitwadhwani](https://buymeacoffee.com/mohitwadhwani)

## License

Released under the Unlicense. See [LICENSE](LICENSE).
