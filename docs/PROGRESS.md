# AI Tutor & Math Helper: progress

Last updated: 23 Nov 2026. Project: `D:\Client\Aitutormathhelpertimeline` (git). Design: Figma file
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
| Screens | All 142 Figma frames built (see `docs/SCREENS.md`) | `ui/` |
| Screen | AI Tutor chat, tool chats, Scan results: streaming answers, See more/less, Explain it, Similar Question, long-press menu, read aloud with player | `ui/chat/` |
| Screen | Scan & Solve: camera, gallery, Check the text, Rotate, Scanning..., Unable to detect, Help tips, Select Language | `ui/scan/` |
| Screen | Six AI tool forms (chips, Advance Parameters, text from photo) | `ui/form/` |
| Screen | Browsing Chat, YouTube Summary, File Upload start sheet (PDF/Word/text read on the phone), Santa AI, Listen Your Text | `ui/prompt/`, `ui/listen/`, `core/util/DocumentText.kt` |
| Screen | History, Bookmarks, Elite Tools sheet, No Connection sheet, review sheet | `ui/history/`, `ui/common/Sheets.kt` |
| Screen | Settings: Change Voice, Change Language, Request Feature, E-mail Support FAQ, Restore Purchases, Promo code (Play redeem), Delete Your Data, Cancel Subscription | `ui/settings/` |
| Backend | **Live** at `https://ai-tutor.zoyaawan4900.workers.dev/` (11 Nov 2026): D1 `ai_tutor`, Firebase project `ai-tutor-dfb1e`, Gemini/Groq/Tavily keys verified with `/health?keys=1`; redeploy with `backend/deploy.ps1` or `npx wrangler deploy` | `backend/` |
| Backend | `/v1/feedback` (Request Feature, support messages) into D1 `feedback`; 35-check test passes | `backend/` |
| PRO | Google Play Billing: real weekly price and 3-day trial on the PRO screen, buy, Restore (PRO screen and Settings); `/v1/purchase` checks the token with Google Play and writes `entitlements` (PRO = 300 questions a day); 46-check test passes | `core/billing/Billing.kt`, `backend/src/purchase.ts` |
| Chat | Daily-limit dialog where the question was sent (reset time + Get PRO); splash never waits on network | `ui/chat/`, `ui/splash/` |
| Chat | Typing bar like Figma "Keyboard open" (2190:10220): handle, text on its own line, + / mic / send pill | `fragment_chat.xml` |
| Forms | Crop step after a photo in the tool forms | `dialog_crop_photo.xml`, `ToolFormFragment` |
| Figma pass | Scan home "What can I help with?" chips, review pill per mode, "How can I improve?" sheet after thumbs-down, Bookmark texts (23 Nov) | `ui/scan/`, `ui/chat/` |
| Languages | All app text translated: Spanish, German, French, Italian, Russian, Portuguese, Japanese | `res/values-*/strings.xml` |

## Still to do

- Build in Android Studio and fix any compile errors (all code was written without a local Gradle build).
- Play Console: create subscription `pro_weekly` (weekly base plan + a 3-day free-trial offer).
- Play Console > Users and permissions: invite a Google Cloud service account (View financial data),
  download its JSON key, then in `backend`: `type key.json | npx wrangler secret put PLAY_SERVICE_ACCOUNT_JSON`
  and `npx wrangler d1 migrations apply ai_tutor --remote` then `npx wrangler deploy`
- Real links for Privacy Policy, Terms and Community Guidelines (`privacy_url`, `terms_url`, `guidelines_url` in strings.xml).

## Figma access

Figma's AI connector limits calls by seat: View/Collab or the Starter plan = 20 calls a month;
Dev/Full seat on a Professional team = 200 calls a day. Use the Dev seat in the "Tonomus Hub" team.
