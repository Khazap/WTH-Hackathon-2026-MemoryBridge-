import { ALLOWED_INTENTS, SYSTEM_PROMPT } from "./prompt.mjs";

const intentSet = new Set(ALLOWED_INTENTS);

export function validateClientRequest(value) {
  if (!value || typeof value !== "object") throw new Error("Request must be a JSON object");
  const message = boundedString(value.message, 2_000);
  if (!message) throw new Error("message is required");
  const language = boundedString(value.language, 80) || "English";
  const summary = boundedString(value.context?.summary, 5_000) ||
    "No relevant approved personal information was found. Do not invent any.";
  const hasPersonalData = value.context?.hasPersonalData === true;

  const history = Array.isArray(value.history)
    ? value.history
        .slice(-10)
        .map((item) => ({
          role: item?.role === "assistant" ? "assistant" : "user",
          content: boundedString(item?.content, 2_000),
        }))
        .filter((item) => item.content)
    : [];

  return { message, language, context: { summary, hasPersonalData }, history };
}

export function buildProviderRequest(input, config) {
  const personalContext = `Selected language: ${input.language}\n${input.context.summary}`;
  const messages = [
    { role: "system", content: SYSTEM_PROMPT },
    { role: "system", content: personalContext },
    ...input.history,
    { role: "user", content: input.message },
  ];
  const body = {
    model: config.model,
    messages,
    max_tokens: config.maxTokens,
    temperature: config.temperature,
  };
  if (config.jsonMode) body.response_format = { type: "json_object" };
  return body;
}

export function extractProviderContent(payload) {
  const content = payload?.choices?.[0]?.message?.content;
  if (typeof content === "string") return content;
  if (Array.isArray(content)) {
    return content
      .map((part) => (typeof part?.text === "string" ? part.text : ""))
      .join("")
      .trim();
  }
  if (typeof payload?.output_text === "string") return payload.output_text;
  return "";
}

export function normalizeStructuredReply(raw) {
  const cleaned = boundedString(raw, 20_000)
    .replace(/^```json\s*/i, "")
    .replace(/^```\s*/, "")
    .replace(/```\s*$/, "")
    .trim();
  if (!cleaned) throw new Error("Provider returned no text");

  let candidate;
  try {
    candidate = JSON.parse(cleaned);
  } catch {
    candidate = { reply: cleaned, intent: "CHAT", parameters: {}, requiresConfirmation: false };
  }

  const reply = boundedString(candidate?.reply, 1_200);
  if (!reply) throw new Error("Provider response has no reply");
  const requestedIntent = boundedString(candidate?.intent, 80).toUpperCase();
  const intent = intentSet.has(requestedIntent) ? requestedIntent : "CHAT";
  const parameters = {};
  if (candidate?.parameters && typeof candidate.parameters === "object" && !Array.isArray(candidate.parameters)) {
    for (const [key, value] of Object.entries(candidate.parameters).slice(0, 10)) {
      if (["string", "number", "boolean"].includes(typeof value)) {
        parameters[boundedString(key, 200)] = boundedString(String(value), 200);
      }
    }
  }

  return {
    reply,
    intent,
    parameters,
    requiresConfirmation:
      intent !== "CHAT" && intentSet.has(requestedIntent) && candidate.requiresConfirmation === true,
  };
}

export function providerConfig(env = process.env) {
  return {
    endpoint: boundedString(env.LLM_ENDPOINT, 2_000),
    apiKey: boundedString(env.LLM_API_KEY, 10_000),
    model: boundedString(env.LLM_MODEL, 300),
    authHeader: boundedString(env.LLM_AUTH_HEADER, 100) || "Authorization",
    authScheme: boundedString(env.LLM_AUTH_SCHEME, 100) || "Bearer",
    timeoutMs: boundedNumber(env.LLM_TIMEOUT_MS, 35_000, 1_000, 120_000),
    maxTokens: boundedNumber(env.LLM_MAX_TOKENS, 350, 64, 2_000),
    temperature: boundedNumber(env.LLM_TEMPERATURE, 0.4, 0, 1.5),
    jsonMode: String(env.LLM_JSON_MODE).toLowerCase() === "true",
  };
}

export function isProviderConfigured(config) {
  return Boolean(config.endpoint && config.apiKey && config.model);
}

function boundedString(value, maxLength) {
  return typeof value === "string" ? value.trim().slice(0, maxLength) : "";
}

function boundedNumber(value, fallback, min, max) {
  const parsed = Number(value);
  return Number.isFinite(parsed) ? Math.min(max, Math.max(min, parsed)) : fallback;
}
