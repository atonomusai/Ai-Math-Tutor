/** Web search for Browsing Chat (Tavily). */
export interface SearchResult {
  title: string;
  url: string;
  content: string;
}

export async function webSearch(query: string, apiKey: string, baseUrl?: string): Promise<SearchResult[]> {
  const base = (baseUrl || "https://api.tavily.com").replace(/\/$/, "");
  const res = await fetch(`${base}/search`, {
    method: "POST",
    headers: { "content-type": "application/json", authorization: `Bearer ${apiKey}` },
    // Never let a slow search hold up the answer for long.
    signal: AbortSignal.timeout(6000),
    body: JSON.stringify({
      query: query.slice(0, 400),
      max_results: 5,
      search_depth: "basic",
      include_answer: false,
    }),
  });
  if (!res.ok) throw new Error(`search failed: ${res.status}`);
  const json: any = await res.json();
  return (json?.results ?? []).slice(0, 5).map((r: any) => ({
    title: String(r?.title ?? ""),
    url: String(r?.url ?? ""),
    content: String(r?.content ?? "").slice(0, 1500),
  }));
}

export function resultsAsContext(results: SearchResult[]): string {
  if (!results.length) return "Web results: none found.";
  const today = new Date().toISOString().slice(0, 10);
  return [
    `Web results (searched ${today}):`,
    ...results.map((r, i) => `[${i + 1}] ${r.title} — ${r.url}\n${r.content}`),
  ].join("\n\n");
}

/** Greetings, thanks and similar small talk: answered directly, no web search needed. */
export function isSmallTalk(text: string): boolean {
  const t = text.trim().toLowerCase().replace(/[!?.,\s]+$/g, "");
  if (!t || t.length > 40) return false;
  return /^(hi+|hy+|hey+|hello+|helo|hii+|yo|salam|salaam|assalam[\s-]*o[\s-]*alaikum|aoa|good (morning|afternoon|evening|night)|thanks?( you)?|thank u|thx|ty|ok(ay)?|k|bye|see you|how are you|who are you|what'?s up|sup|nice|great|cool)( there| ai| tutor)?$/.test(t);
}
