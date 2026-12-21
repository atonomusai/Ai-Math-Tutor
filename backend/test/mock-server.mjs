// Fake Gemini, Groq, Tavily and Google sign-in keys, for testing the Worker offline.
// Special words in the question change the behaviour:
//   ALLBUSY  -> every Gemini model answers 429 (limit reached), so Groq must answer
//   NOBODY   -> Gemini and Groq both answer 429, so the app gets "busy"
//   ADULT    -> Gemini blocks the request for safety (like a nude photo)
//   SHORTREPLY -> Gemini answers just "It" (a cut-off reply)
import http from "node:http";

export function startMock(port, publicJwk) {
  const seen = []; // requests received, for the test to inspect
  const server = http.createServer(async (req, res) => {
    let raw = "";
    for await (const c of req) raw += c;
    const url = new URL(req.url, "http://x");
    let body = {};
    try { body = JSON.parse(raw); } catch {}
    seen.push({ path: url.pathname, body, raw, headers: req.headers });
    const text = JSON.stringify(body);

    if (url.pathname === "/jwks") {
      res.writeHead(200, { "content-type": "application/json" });
      return res.end(JSON.stringify({ keys: [publicJwk] }));
    }

    // Key checks for /health?keys=1: model lookups and Tavily usage.
    if (req.method === "GET" && /^\/v1beta\/models\/[^:]+$/.test(url.pathname)) {
      const ok = req.headers["x-goog-api-key"] === "test-gemini";
      res.writeHead(ok ? 200 : 400, { "content-type": "application/json" });
      return res.end("{}");
    }
    if (req.method === "GET" && url.pathname === "/openai/v1/models") {
      res.writeHead(200, { "content-type": "application/json" });
      return res.end(JSON.stringify({ data: [{ id: "openai/gpt-oss-120b" }, { id: "openai/gpt-oss-20b" }] }));
    }
    if (req.method === "GET" && url.pathname === "/usage") {
      res.writeHead(200, { "content-type": "application/json" });
      return res.end("{}");
    }
    const o = url.pathname.match(/^\/v1beta\/models\/(.+):generateContent$/);
    if (o) {
      if (decodeURIComponent(o[1]) === "gemini-busy") {
        res.writeHead(429, { "content-type": "application/json" });
        return res.end("{}");
      }
      if (text.includes("QURVTFQ")) { // base64 of "ADULT" in the photo
        res.writeHead(200, { "content-type": "application/json" });
        return res.end(JSON.stringify({ promptFeedback: { blockReason: "SAFETY" } }));
      }
      if (text.includes("keyword index")) {
        res.writeHead(200, { "content-type": "application/json" });
        return res.end(JSON.stringify({ candidates: [{ content: { parts: [{ text: '["photosynthesis", "chlorophyll", "glucose"]' }] } }] }));
      }
      const hasImage = !!body?.contents?.[0]?.parts?.some((p) => p.inline_data);
      res.writeHead(200, { "content-type": "application/json" });
      return res.end(JSON.stringify({ candidates: [{ content: { parts: [{ text: hasImage ? "سلام دنیا" : "" }] } }] }));
    }
    const m = url.pathname.match(/^\/v1beta\/models\/(.+):streamGenerateContent$/);
    if (m) {
      const model = decodeURIComponent(m[1]);
      if (model === "gemini-busy" || text.includes("ALLBUSY") || text.includes("NOBODY")) {
        res.writeHead(429, { "content-type": "application/json" });
        return res.end('{"error":{"code":429,"status":"RESOURCE_EXHAUSTED"}}');
      }
      if (text.includes("ADULT")) {
        res.writeHead(200, { "content-type": "text/event-stream" });
        res.write(`data: ${JSON.stringify({ promptFeedback: { blockReason: "PROHIBITED_CONTENT" } })}\r\n\r\n`);
        return res.end();
      }
      if (text.includes("SHORTREPLY")) {
        res.writeHead(200, { "content-type": "text/event-stream" });
        res.write(`data: ${JSON.stringify({ candidates: [{ content: { parts: [{ text: "It" }] }, finishReason: "STOP" }] })}\r\n\r\n`);
        return res.end();
      }
      const last = body.contents.at(-1);
      const hasImage = last.parts.some((p) => p.inline_data);
      const hasVideo = last.parts.some((p) => p.file_data);
      res.writeHead(200, { "content-type": "text/event-stream" });
      const chunks = [
        { candidates: [{ content: { parts: [{ text: "thinking...", thought: true }] } }] },
        { candidates: [{ content: { parts: [{ text: `Hello from ${model}. ` }] } }] },
        { candidates: [{ content: { parts: [{ text: `image=${hasImage} video=${hasVideo}` }] }, finishReason: "STOP" }] },
      ];
      for (const c of chunks) res.write(`data: ${JSON.stringify(c)}\r\n\r\n`);
      return res.end();
    }

    if (url.pathname === "/openai/v1/chat/completions") {
      if (text.includes("NOBODY")) {
        res.writeHead(429, { "content-type": "application/json" });
        return res.end('{"error":{"message":"rate limit"}}');
      }
      res.writeHead(200, { "content-type": "text/event-stream" });
      res.write(`data: ${JSON.stringify({ choices: [{ delta: { reasoning: "hmm" } }] })}\n\n`);
      res.write(`data: ${JSON.stringify({ choices: [{ delta: { content: `Groq ${body.model} here.` } }] })}\n\n`);
      res.write(`data: ${JSON.stringify({ choices: [{ delta: {}, finish_reason: "stop" }] })}\n\n`);
      res.write("data: [DONE]\n\n");
      return res.end();
    }

    if (url.pathname === "/openai/v1/audio/transcriptions") {
      res.writeHead(200, { "content-type": "application/json" });
      return res.end(JSON.stringify({ text: " hello world " }));
    }

    // Google sign-in for the Play service account
    if (req.method === "POST" && url.pathname === "/token") {
      const ok = raw.includes("assertion=");
      res.writeHead(ok ? 200 : 400, { "content-type": "application/json" });
      return res.end(JSON.stringify({ access_token: "play-access", expires_in: 3600 }));
    }

    // Google Play subscriptions v2
    const p = url.pathname.match(/^\/androidpublisher\/v3\/applications\/([^/]+)\/purchases\/subscriptionsv2\/tokens\/(.+)$/);
    if (req.method === "GET" && p) {
      if (req.headers.authorization !== "Bearer play-access") { res.writeHead(401); return res.end(); }
      const tok = decodeURIComponent(p[2]);
      const day = 24 * 3600 * 1000;
      const subs = {
        "good-token": { subscriptionState: "SUBSCRIPTION_STATE_ACTIVE", lineItems: [{ productId: "pro_weekly", expiryTime: new Date(Date.now() + 7 * day).toISOString() }] },
        "old-token": { subscriptionState: "SUBSCRIPTION_STATE_EXPIRED", lineItems: [{ productId: "pro_weekly", expiryTime: new Date(Date.now() - day).toISOString() }] },
      };
      if (!subs[tok]) { res.writeHead(404, { "content-type": "application/json" }); return res.end("{}"); }
      res.writeHead(200, { "content-type": "application/json" });
      return res.end(JSON.stringify(subs[tok]));
    }

    if (url.pathname === "/search") {
      res.writeHead(200, { "content-type": "application/json" });
      return res.end(JSON.stringify({
        results: [
          { title: "Result One", url: "https://example.com/1", content: "Fresh fact number one." },
          { title: "Result Two", url: "https://example.com/2", content: "Fresh fact number two." },
        ],
      }));
    }

    res.writeHead(404);
    res.end();
  });
  return new Promise((resolve) => server.listen(port, "127.0.0.1", () => resolve({ server, seen })));
}
