import test from "node:test";
import assert from "node:assert/strict";
import {
  buildProviderRequest,
  normalizeStructuredReply,
  validateClientRequest,
} from "./lib.mjs";

test("validates and bounds client history", () => {
  const input = validateClientRequest({
    message: "Tell me about Mei Ling",
    language: "English",
    context: { summary: "Mei Ling is the user's daughter.", hasPersonalData: true },
    history: Array.from({ length: 14 }, (_, index) => ({ role: "user", content: `message ${index}` })),
  });
  assert.equal(input.history.length, 10);
  assert.equal(input.context.hasPersonalData, true);
});

test("unknown intent safely becomes CHAT", () => {
  const result = normalizeStructuredReply(JSON.stringify({
    reply: "Let us stay here and talk.",
    intent: "DELETE_DATABASE",
    parameters: { dangerous: true },
    requiresConfirmation: true,
  }));
  assert.equal(result.intent, "CHAT");
  assert.equal(result.requiresConfirmation, false);
});

test("plain provider text is accepted as ordinary chat", () => {
  const result = normalizeStructuredReply("I am here with you. How are you feeling?");
  assert.equal(result.intent, "CHAT");
  assert.match(result.reply, /here with you/);
});

test("empty provider response is rejected", () => {
  assert.throws(() => normalizeStructuredReply("  "), /no text/);
});

test("provider request includes the safety prompt and bounded local context", () => {
  const input = validateClientRequest({
    message: "What was my job?",
    context: { summary: "Former occupation: retired hawker", hasPersonalData: true },
  });
  const body = buildProviderRequest(input, {
    model: "demo-model",
    maxTokens: 350,
    temperature: 0.4,
    jsonMode: false,
  });
  assert.equal(body.model, "demo-model");
  assert.match(body.messages[0].content, /Never invent personal memories/);
  assert.match(body.messages[1].content, /retired hawker/);
});
