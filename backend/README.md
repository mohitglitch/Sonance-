# Sonance AI & Playlist Backend

Secure backend proxy for Sonance's AI-Powered Automated Playlist Maker and optional Spotify Public Playlist Import.
API keys and client secrets live **only** in server environment variables and are never shipped in the Android APK.

## Supported AI Providers

- **Google Gemini** (`GEMINI_API_KEY`)
- **OpenAI / OpenAI-Compatible** (`OPENAI_API_KEY` or `AI_API_KEY`, optional `AI_BASE_URL` for Groq / OpenRouter / Together / etc.)
- **Local Ollama** (`OLLAMA_BASE_URL=http://127.0.0.1:11434/v1`, `AI_MODEL=llama3.1`)

## Optional Spotify Public Playlist Proxy

Set `SPOTIFY_CLIENT_ID` and `SPOTIFY_CLIENT_SECRET` to allow importing public Spotify playlists without requiring users to log into Spotify. Users can also connect their personal Spotify account directly in the app via OAuth 2.0 PKCE.

## Environment Variables

| Variable | Description | Default |
|---|---|---|
| `PORT` | HTTP server port | `8787` |
| `AI_PROVIDER` | `gemini`, `openai`, or `ollama` | Auto-detected from keys |
| `GEMINI_API_KEY` | Google Gemini API key | - |
| `OPENAI_API_KEY` | OpenAI (or compatible) API key | - |
| `AI_BASE_URL` | Custom OpenAI-compatible base URL | Provider default |
| `AI_MODEL` | Model name | `gemini-2.5-flash` / `gpt-4o-mini` / `llama3.1` |
| `SONANCE_BACKEND_TOKEN` | Optional bearer token required by `/api/*` (except `/api/health`) | - |
| `SPOTIFY_CLIENT_ID` | Optional Spotify App Client ID (for public playlist import proxy) | - |
| `SPOTIFY_CLIENT_SECRET` | Optional Spotify App Client Secret | - |

## Running & Android Networking

```bash
GEMINI_API_KEY="your-key" node backend/server.mjs
```

- **Android Emulator**: Use `http://10.0.2.2:8787` (automatically suggested on emulators).
- **Physical Device over USB (`adb reverse`)**: Run `adb reverse tcp:8787 tcp:8787` and use `http://127.0.0.1:8787`.
- **Physical Device over Wi-Fi / LAN**: Use your computer's LAN IP, e.g. `http://192.168.1.25:8787` (ensure port `8787` is allowed in your firewall).
- **Production**: Deploy behind HTTPS and set your `https://...` URL in **Configure Server** (or build with `-PSONANCE_BACKEND_URL=https://...`).

## Running Backend Tests

```bash
node --test backend/test_backend.mjs
```
