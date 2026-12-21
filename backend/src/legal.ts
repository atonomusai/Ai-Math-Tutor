/**
 * Privacy Policy, Terms of Use and Community Guidelines, served by the Worker at /privacy, /terms
 * and /guidelines so the app links to real pages (Play rejects placeholder links).
 * DRAFT written from what the app and this backend actually do — the app owner must review it,
 * add the publisher's legal name and contact email, and update it whenever data use changes.
 */

const UPDATED = "14 December 2026";

const page = (title: string, body: string) => `<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${title} · AI Tutor &amp; Math Helper</title>
<style>
  body{margin:0;background:#000;color:#e8e8ea;font:16px/1.6 system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
  main{max-width:720px;margin:0 auto;padding:24px 20px 64px}
  h1{font-size:28px;line-height:1.25;margin:8px 0 4px;color:#fff}
  h2{font-size:19px;margin:28px 0 8px;color:#fff}
  p,li{color:#c9c9cd} a{color:#c79bf7} .muted{color:#88898d;font-size:14px}
  ul{padding-left:22px}
</style></head>
<body><main><h1>${title}</h1><p class="muted">AI Tutor &amp; Math Helper · Last updated ${UPDATED}</p>${body}</main></body></html>`;

export const PRIVACY_HTML = page("Privacy Policy", `
<p>This policy explains what the AI Tutor &amp; Math Helper app ("the app", "we") collects, why, and the choices you have.
The app works without an account: there is no sign-up and we never ask for your name, phone number or address.</p>

<h2>What we collect and why</h2>
<ul>
  <li><b>An anonymous app ID.</b> When you open the app it signs in anonymously with Google Firebase. This random ID lets our server answer your questions and count your daily free questions. It is not linked to your name or Google account.</li>
  <li><b>A hashed device identifier.</b> We send a one-way scrambled (SHA-256) version of your device's Android ID, so free daily questions cannot be reset by reinstalling the app. We use it only for this limit and to prevent abuse.</li>
  <li><b>What you send to get an answer.</b> Your questions, photos you scan, text read from files you attach, YouTube links and voice recordings (for voice typing) are sent to our server to produce the answer. They are processed by our AI providers (Google Gemini and Groq) and, for Browsing Chat, your question is sent to our web search provider (Tavily). Don't include personal details (such as phone numbers or ID numbers) you don't want processed — for example in a CV you upload.</li>
  <li><b>Usage counts.</b> For each day we store how many questions your anonymous ID and device used, and which AI service answered, to apply limits and keep the service running.</li>
  <li><b>Feedback.</b> If you send a feature request, a support message or a reason after a thumbs-down, we store that message (and your email if you choose to add it) to reply and improve the app.</li>
  <li><b>Purchases.</b> Subscriptions are handled by Google Play. We receive a purchase token from Google Play to confirm your subscription; we never see your payment card details.</li>
  <li><b>Crash reports and app analytics.</b> Firebase Crashlytics and Google Analytics for Firebase collect crash details and how the app's screens are used (device model, Android version, app version, approximate events). This helps us fix bugs.</li>
</ul>

<h2>What stays on your phone</h2>
<p>Your chat history, bookmarks, scanned photos and documents are saved on your phone, not on our server. Android may include them in your own Google backup so they come back after reinstalling. You can delete them at any time in <b>Settings › Delete Your Data</b>.</p>

<h2>How long we keep data</h2>
<ul>
  <li>Questions, photos and files are used to produce the answer and are not stored on our server afterwards.</li>
  <li>Daily usage counts, feedback messages and subscription records are kept only as long as needed to run the service, answer you and meet legal duties. You can ask us to delete feedback you sent (see below).</li>
</ul>

<h2>Sharing</h2>
<p>We don't sell your data. We share it only with the services that run the app: Google Firebase (sign-in, analytics, crash reports), Google Gemini and Groq (AI answers), Tavily (web search in Browsing Chat), Cloudflare (our server) and Google Play (purchases). Each uses the data only to provide its service to us.</p>

<h2>Children</h2>
<p>The app is a study helper. If you are under the age at which you may agree to this policy in your country, please use the app with a parent's or guardian's permission. The app blocks adult content in every feature.</p>

<h2>Your choices</h2>
<ul>
  <li>Delete your chats and files on the phone: Settings › Delete Your Data.</li>
  <li>Cancel a subscription: Settings › Cancel Subscription (Google Play).</li>
  <li>Ask us a question or ask us to delete feedback you sent: Settings › Help &amp; Support › Something else.</li>
</ul>

<h2>Changes</h2>
<p>We will update this page when the way we use data changes, and change the date at the top.</p>
`);

export const TERMS_HTML = page("Terms of Use", `
<p>By using AI Tutor &amp; Math Helper you agree to these terms. If you don't agree, please don't use the app.</p>

<h2>The service</h2>
<p>The app gives AI-generated help with studying: solving and explaining problems, writing, translation, summaries and more. Answers are produced automatically and can be wrong. Check important answers, and follow your school's rules on using AI for homework and exams.</p>

<h2>Free use and AI Tutor Pro</h2>
<ul>
  <li>Free users get a set number of questions each day. Free questions reset every day.</li>
  <li>AI Tutor Pro is a weekly subscription sold through Google Play. When a free trial is offered, you are charged at the end of the trial unless you cancel before it ends.</li>
  <li>The subscription renews automatically every week until you cancel. You can cancel any time in Google Play (Settings › Cancel Subscription in the app); you keep Pro until the end of the period you paid for.</li>
  <li>Prices are shown in the app before you buy. Refunds follow Google Play's refund policy.</li>
</ul>

<h2>Acceptable use</h2>
<p>Don't use the app to create or share adult, hateful, violent or illegal content, to harm or harass others, or to try to break, overload or misuse the service. We may limit or stop access for misuse. See the Community Guidelines.</p>

<h2>Your content</h2>
<p>You keep the rights to what you send. You allow us and our providers to process it only to give you answers (see the Privacy Policy). Don't send content you don't have the right to use.</p>

<h2>No warranty</h2>
<p>The app is provided "as is". To the extent the law allows, we are not responsible for losses caused by relying on AI answers or by the service being unavailable.</p>

<h2>Changes</h2>
<p>We may update these terms; the date at the top shows the latest version. Continuing to use the app means you accept the updated terms.</p>
`);

export const GUIDELINES_HTML = page("Community Guidelines", `
<p>AI Tutor &amp; Math Helper is a place to learn. To keep it safe for every student:</p>
<ul>
  <li><b>Study topics only.</b> Ask about school subjects, writing, languages, code and general knowledge.</li>
  <li><b>No adult content.</b> Sexual content, nudity or requests for it are blocked in every feature, including photos and files.</li>
  <li><b>No harm.</b> No hateful, violent or dangerous requests, and nothing meant to bully or harass anyone.</li>
  <li><b>Be honest at school.</b> Use the answers to understand, not to cheat on tests or exams.</li>
  <li><b>Protect privacy.</b> Don't upload other people's personal details, and avoid sharing your own (phone, address, ID numbers).</li>
  <li><b>Report problems.</b> If an answer is wrong or inappropriate, long-press it and choose "Report response", or tap thumbs-down and tell us why.</li>
</ul>
<p>Breaking these guidelines can lead to limits on your use of the app.</p>
`);
