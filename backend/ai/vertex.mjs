// Gemini on Vertex AI. An adapter takes a request and gives back the model's answer as an object.

export function vertex({ project, accessToken, fetch = globalThis.fetch }) {
  return async ({ model, thinking, prompt, image, schema, maxOutputTokens, signal }) => {
    const response = await fetch(
      `https://aiplatform.googleapis.com/v1/projects/${project}/locations/global/publishers/google/models/${model}:generateContent`,
      {
        method: 'POST',
        signal,
        headers: { authorization: `Bearer ${await accessToken()}`, 'content-type': 'application/json' },
        body: JSON.stringify({
          contents: [{ role: 'user', parts: [...(image ? [{ inlineData: image }] : []), { text: prompt }] }],
          generationConfig: {
            responseMimeType: 'application/json',
            responseSchema: schema,
            maxOutputTokens,
            ...(thinking ? { thinkingConfig: { thinkingLevel: thinking } } : {}),
          },
        }),
      },
    );
    // The body of an error can quote the request, so only the status goes to the log.
    if (!response.ok) throw new Error(`Vertex answered ${response.status}`);
    const body = await response.json();
    const candidate = body.candidates?.[0];
    const answer = candidate?.content?.parts?.filter((part) => !part.thought).map((part) => part.text ?? '').join('');
    if (!answer) throw new Error(`no answer (${candidate?.finishReason ?? body.promptFeedback?.blockReason ?? 'unknown'})`);
    return { answer: JSON.parse(answer), usage: body.usageMetadata };
  };
}

/** The function's own identity, from Google's metadata server. Kept until shortly before it expires. */
export function serviceAccountToken() {
  let token;
  let expires = 0;
  return async () => {
    if (Date.now() < expires) return token;
    const response = await fetch('http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token', {
      headers: { 'metadata-flavor': 'Google' },
    });
    if (!response.ok) throw new Error(`metadata server answered ${response.status}`);
    const body = await response.json();
    token = body.access_token;
    expires = Date.now() + (body.expires_in - 120) * 1000;
    return token;
  };
}
