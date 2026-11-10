# AI Tutor & Math Helper

Android app (Kotlin, XML views) with 15 AI features, built from the Figma design
"AI – Tutor – Maths Helper". 40-day plan: 11 Nov – 20 Dec 2026 (see `docs/`).

## Stack

| Part | Choice |
| --- | --- |
| App | Kotlin, XML layouts + ViewBinding, Fragments, Navigation component (nav_graph.xml + Safe Args), Material Components, MVVM + Clean Architecture, Hilt |
| On the phone | Room (`chat_history.db`), DataStore (`app_prefs`), CameraX, ML Kit text recognition + translation, Android TTS and speech recognition |
| Backend | Cloudflare Worker (TypeScript) + D1, in `backend/` from Day 4 |
| AI | Gemini 3.1 / 3.5 Flash-Lite, Groq GPT-OSS as backup |
| Firebase | Anonymous Auth (no login screen), Remote Config, Crashlytics, Analytics only |

No chats or files are stored on a server. History and bookmarks live in Room and come back
after reinstall through Android Auto Backup (`res/xml/data_extraction_rules.xml`).

## Project layout

```
app/src/main/java/com/autonoumus/ai/aitutormathhelpertimeline/
  AiTutorApp.kt, MainActivity.kt (single activity, NavHostFragment)
  core/model/Feature.kt      the 15 features and their backend ids
  core/database/             Room: conversations, messages
  core/datastore/            AppPreferences
  di/                        Hilt modules (storage, network)
  ui/                        fragments (PlaceholderFragment until each screen is built)
app/src/main/res/
  values/colors.xml          Figma colour variables
  values/themes.xml          dark Material 3 theme
  navigation/nav_graph.xml   every screen in the app
  layout/                    one XML layout per screen
```

## Day 1 setup you do once

1. **Gemini key**: https://aistudio.google.com/apikey (free tier).
2. **Groq key**: https://console.groq.com/keys.
3. **Tavily key**: https://app.tavily.com.
4. **Cloudflare account** (free): https://dash.cloudflare.com, needed on Day 4.
5. **Firebase project**: add an Android app with package
   `com.autonoumus.ai.aitutormathhelpertimeline`, enable **Anonymous** sign-in, download
   `google-services.json` into `app/`. On Day 4 the Firebase lines in `app/build.gradle.kts`
   are switched on.

Keep the API keys out of Git; they go into the Worker as secrets on Day 4.

## Backend address

Add to `local.properties` (not committed):

```
BACKEND_BASE_URL=https://ai-tutor.<your-subdomain>.workers.dev/
```

Without it, debug builds use `http://10.0.2.2:8787/` (the emulator reaching `wrangler dev` on this PC).
