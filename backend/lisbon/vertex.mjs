// Gemini on Vertex AI, for a conversation with tools and for single questions. Every call is counted, in dollars.

/** Dollars per million tokens: input, cached input, output. Google's price page, read on 2026-12-29. */
const prices = {
  'gemini-4-hydrogen': [1.5, 0.075, 7.5],
  'gemini-helium': [1.5, 0.075, 7.5],
  'gemini-3.8-flash': [1.5, 0.15, 7.5], // half of this until 2026-12-31
  'gemini-3.5-flash-lite': [0.3, 0.03, 2.5],
};
const perSearch = 0.014; // after 5,000 free ones a month

export function meter({ budget = Infinity } = {}) {
  const total = { dollars: 0, calls: 0, input: 0, cached: 0, output: 0, searches: 0, byUse: {} };
  return {
    total,
    get searchDollars() { return total.searches * perSearch; },
    check() { if (total.dollars >= budget) throw new Error('the budget of this run is used up'); },
    add(use, model, usage = {}, searches = 0) {
      const [input, cached, output] = prices[model];
      const hit = usage.cachedContentTokenCount ?? 0;
      const read = (usage.promptTokenCount ?? 0) + (usage.toolUsePromptTokenCount ?? 0) - hit;
      const wrote = (usage.candidatesTokenCount ?? 0) + (usage.thoughtsTokenCount ?? 0);
      const dollars = (read * input + hit * cached + wrote * output) / 1e6;
      total.dollars += dollars; total.calls++; total.input += read; total.cached += hit; total.output += wrote; total.searches += searches;
      total.byUse[use] = (total.byUse[use] ?? 0) + dollars;
    },
  };
}

export function vertex({ project, accessToken, meter, fetch = globalThis.fetch }) {
  async function generate(use, model, body, timeout = 60_000) {
    meter.check();
    for (let attempt = 0; ; attempt++) {
      let response;
      try {
        response = await fetch(
          `https://aiplatform.googleapis.com/v1/projects/${project}/locations/global/publishers/google/models/${model}:generateContent`,
          {
            method: 'POST', signal: AbortSignal.timeout(timeout),
            headers: { authorization: `Bearer ${await accessToken()}`, 'content-type': 'application/json' }, body: JSON.stringify(body),
          },
        );
      } catch (error) {
        if (attempt === 1) throw error;
        continue;
      }
      if (response.ok) {
        const answer = await response.json();
        const candidate = answer.candidates?.[0];
        meter.add(use, model, answer.usageMetadata, candidate?.groundingMetadata?.webSearchQueries?.length ?? 0);
        if (!candidate?.content?.parts) throw new Error(`no answer (${candidate?.finishReason ?? answer.promptFeedback?.blockReason ?? 'unknown'})`);
        return candidate;
      }
      if (![429, 500, 503].includes(response.status) || attempt === 3) {
        const reason = await response.json().catch(() => null); // only its status: the message can quote the request
        throw new Error(`Vertex answered ${response.status} ${reason?.error?.status ?? ''}`);
      }
      await new Promise((done) => setTimeout(done, 2000 * 2 ** attempt));
    }
  }
  const textOf = (candidate) => candidate.content.parts.filter((part) => !part.thought).map((part) => part.text ?? '').join('');
  const thinkingConfig = (thinking) => (thinking ? { thinkingConfig: { thinkingLevel: thinking } } : {});

  return {
    /** One step of a conversation. Gives the model's whole turn back, which has to go into the next request as it is. */
    async step({ use, model, thinking, system, contents, tools, timeout }) {
      const candidate = await generate(use, model, {
        systemInstruction: { parts: [{ text: system }] }, contents, tools: [{ functionDeclarations: tools }],
        generationConfig: { maxOutputTokens: 16_000, ...thinkingConfig(thinking) },
      }, timeout);
      return { content: candidate.content, calls: candidate.content.parts.filter((part) => part.functionCall).map((part) => part.functionCall) };
    },
    async ask({ use, model, thinking, prompt, schema }) {
      return JSON.parse(textOf(await generate(use, model, {
        contents: [{ role: 'user', parts: [{ text: prompt }] }],
        generationConfig: { responseMimeType: 'application/json', responseSchema: schema, maxOutputTokens: 6000, ...thinkingConfig(thinking) },
      })));
    },
    /** Google Search through a small model: what it found, with numbers that point to the pages. */
    async search({ use, model, query, instruction }) {
      const candidate = await generate(use, model, {
        contents: [{ role: 'user', parts: [{ text: `${instruction}\n\nQuery: ${query}` }] }], tools: [{ googleSearch: {} }],
        generationConfig: { maxOutputTokens: 3000 },
      });
      const found = candidate.groundingMetadata ?? {};
      let text = Buffer.from(textOf(candidate));
      for (const { segment, groundingChunkIndices } of [...(found.groundingSupports ?? [])].sort((a, b) => b.segment.endIndex - a.segment.endIndex)) {
        const marks = Buffer.from(groundingChunkIndices.map((index) => `[${index + 1}]`).join(''));
        text = Buffer.concat([text.subarray(0, segment.endIndex), marks, text.subarray(segment.endIndex)]);
      }
      return { text: text.toString(), pages: (found.groundingChunks ?? []).map(({ web }) => ({ title: web?.title, url: web?.uri })), queries: found.webSearchQueries ?? [] };
    },
  };
}
