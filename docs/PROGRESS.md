# AI Tutor & Math Helper: progress

Last updated: 10 Nov 2026. Project: `D:\Client\Aitutormathhelpertimeline` (git). Design: Figma file
`1l0QY7UPrtk3uLw0QbuHn5` ("AI – Tutor – Maths Helper"), page "UI Screens" (`0:1`), components page `24:850`.

## Decisions (fixed)

- Kotlin, **XML views** + ViewBinding, single activity + nav_graph.xml, Hilt, Room, DataStore. Not Compose.
- **No login or sign-up screens.** Firebase Anonymous Auth runs silently.
- Backend = **Cloudflare Worker + D1** (`backend/`). Firebase only for Anonymous Auth, Remote Config,
  Crashlytics, Analytics. No Firestore or Cloud Storage. History stays on the phone (Room) and comes back
  after reinstall through Android Auto Backup.
- Free tiers first (about 100 daily users), switch Gemini to paid at about 80–90 daily users.
- Font DM Sans (`res/font`), colours from Figma variables (`values/colors.xml`), text styles in
  `values/styles_text.xml`. Figma images go in `res/drawable-nodpi`, icons as vector drawables.

## Done

| Area | What | Where |
| --- | --- | --- |
| Setup | Project, Hilt, Room (conversations, messages), DataStore, Retrofit/OkHttp, backup rules | `app/` |
| Design system | DM Sans, colours, text styles, card/pill/chip shapes | `res/` |
| Screen | Splash | `ui/splash/SplashFragment`, `fragment_splash.xml` |
| Screen | Get Started | `ui/onboarding/GetStartedFragment`, `fragment_get_started.xml` |
| Screen | Onboarding | `ui/onboarding/OnboardingFragment`, `fragment_onboarding.xml` |
| Screen | Purchase (PRO, UI only) | `ui/purchase/PurchaseFragment`, `fragment_purchase.xml` |
| Screen | Tools home (header, Flashcard card, Elite Tools, AI Tools, bottom bar, tooltip) | `ui/tools/ToolsFragment`, `fragment_tools.xml` |
| Shared | Bottom bar (Tools, Scan & Solve, History, AI Tutor button) | `ui/common/BottomNav.kt`, `view_bottom_nav.xml` |
| Backend | Worker: `/v1/chat` (streamed, all 14 AI features), `/v1/config`, `/v1/transcribe`; Gemini → Groq fallback; Tavily search; Firebase token check; daily limits in D1; 30-check local test passes | `backend/` |
| App ↔ backend | `AiChatClient` (streamed answers as a Flow), `BackendApi`, auth interceptor | `core/network/` |
| Docs | API keys and accounts setup (Claude doc), cost plan, 40-day timeline PDF | `docs/` |

## Still to do

- Screens from Figma: Scan & Solve camera + crop + result, AI Tutor chat, tool form screens
  (Learning Assistant, Content Generator, Language, Essay Helper, Summarizer, Code Enhancer),
  Browsing Chat, Listen Your Text, YouTube Summary, Santa AI, file upload, History, Bookmarks,
  Settings, Elite Tools sheet, Notification permission, dialogs.
- Hook screens to the backend (`AiChatClient`), save chats in Room.
- Firebase: add `google-services.json`, switch `AuthModule` to a Firebase token provider, enable the
  Firebase lines in `app/build.gradle.kts`.
- Deploy the backend (steps in `backend/README.md`) once the Gemini, Groq and Tavily keys exist.
- Build in Android Studio and fix any compile errors (code was written without a local Gradle build).

## Figma access

Figma's AI connector limits calls by seat: View/Collab or the Starter plan = 20 calls a month;
Dev/Full seat on a Professional team = 200 calls a day. Use the Dev seat in the "Tonomus Hub" team.
