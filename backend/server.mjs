import { createServer } from "node:http";
import { existsSync, readFileSync } from "node:fs";
import {
  buildProviderRequest,
  extractProviderContent,
  isProviderConfigured,
  normalizeStructuredReply,
  providerConfig,
  validateClientRequest,
} from "./lib.mjs";

loadLocalEnv();

const config = providerConfig();
const host = process.env.HOST || "127.0.0.1";
const port = Number(process.env.PORT || 8787);
const providerHost = safeProviderHost(config.endpoint);

const server = createServer(async (request, response) => {
  const requestId = crypto.randomUUID();
  setJsonHeaders(response, requestId);

  if (request.method === "GET" && request.url === "/health") {
    return send(response, 200, { status: "ok", providerConfigured: isProviderConfigured(config) });
  }
  if (request.method !== "POST" || request.url !== "/v1/chat") {
    return send(response, 404, { error: { code: "not_found", message: "Not found" } });
  }
  if (!isProviderConfigured(config)) {
    return send(response, 503, {
      error: { code: "provider_not_configured", message: "LLM provider is not configured" },
    });
  }

  try {
    const clientInput = validateClientRequest(await readJson(request));
    const startedAt = Date.now();
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), config.timeoutMs);
    let providerResponse;
    try {
      providerResponse = await fetch(config.endpoint, {
        method: "POST",
        signal: controller.signal,
        headers: {
          "Content-Type": "application/json",
          [config.authHeader]: `${config.authScheme} ${config.apiKey}`.trim(),
        },
        body: JSON.stringify(buildProviderRequest(clientInput, config)),
      });
    } finally {
      clearTimeout(timeout);
    }

    if (!providerResponse.ok) {
      const status = providerResponse.status === 429 ? 429 : 502;
      const durationMs = Date.now() - startedAt;
      console.warn(`[MemoryKakiAI][${requestId}] provider=${providerHost} model=${config.model} status=${providerResponse.status} durationMs=${durationMs}`);
      return send(response, status, {
        error: {
          code: providerResponse.status === 429 ? "rate_limited" : "provider_unavailable",
          message: providerResponse.status === 429 ? "Provider rate limit reached" : "Provider request failed",
        },
      });
    }

    const providerJson = await providerResponse.json();
    const normalized = normalizeStructuredReply(extractProviderContent(providerJson));
    console.info(`[MemoryKakiAI][${requestId}] provider=${providerHost} model=${config.model} status=200 durationMs=${Date.now() - startedAt}`);
    return send(response, 200, normalized);
  } catch (error) {
    const aborted = error?.name === "AbortError";
    const clientError = error instanceof SyntaxError || /required|JSON object|too large/i.test(error?.message || "");
    const status = aborted ? 504 : clientError ? 400 : 502;
    const code = aborted ? "provider_timeout" : clientError ? "invalid_request" : "invalid_provider_response";
    console.warn(`[MemoryKakiAI][${requestId}] provider=${providerHost} model=${config.model} status=${status} code=${code}`);
    if (error?.stack) console.warn(`[MemoryKakiAI][${requestId}] stack=${String(error.stack).slice(0, 2000)}`);
    return send(response, status, { error: { code, message: safeErrorMessage(code) } });
  }
});

server.listen(port, host, () => {
  console.log(`MemoryBridge proxy listening on http://${host}:${port}`);
  console.log(`[MemoryKakiAI] provider=${providerHost || "not_configured"} model=${config.model || "not_configured"} configured=${isProviderConfigured(config)}`);
});

function safeProviderHost(endpoint) {
  try { return new URL(endpoint).host; } catch { return "invalid_endpoint"; }
}

function setJsonHeaders(response, requestId) {
  response.setHeader("Content-Type", "application/json; charset=utf-8");
  response.setHeader("Cache-Control", "no-store");
  response.setHeader("X-Request-Id", requestId);
}

function send(response, status, body) {
  response.writeHead(status);
  response.end(JSON.stringify(body));
}

async function readJson(request) {
  const chunks = [];
  let size = 0;
  for await (const chunk of request) {
    size += chunk.length;
    if (size > 64 * 1024) throw new Error("Request body too large");
    chunks.push(chunk);
  }
  return JSON.parse(Buffer.concat(chunks).toString("utf8"));
}

function safeErrorMessage(code) {
  if (code === "provider_timeout") return "Provider request timed out";
  if (code === "invalid_request") return "Invalid request";
  return "Provider returned an invalid response";
}

function loadLocalEnv() {
  const path = new URL("./.env", import.meta.url);
  if (!existsSync(path)) return;
  for (const line of readFileSync(path, "utf8").split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith("#")) continue;
    const separator = trimmed.indexOf("=");
    if (separator <= 0) continue;
    const key = trimmed.slice(0, separator).trim();
    const value = trimmed.slice(separator + 1).trim().replace(/^['"]|['"]$/g, "");
    if (!(key in process.env)) process.env[key] = value;
  }
}
