---
trigger: model_decision
description: Apply when implementing, editing, or testing AI Vision invoice scanning, AI Low-Stock alerts, Gemini API / OpenRouter clients, prompts, or JSON schemas
---

# AI Integration Rules (Gemini 2.5 Flash + OpenRouter Fallback)

## 1. Provider Abstraction & Configuration
- Route all AI calls through `AiProviderClient` (default implementation: `GeminiAiClient` using `gemini-2.5-flash`; fallback implementation: `OpenRouterAiClient` switchable via `app.ai.provider`).
- Externalize ALL prompts and JSON Schemas into `backend/src/main/resources/prompts/`:
  - `receipt-vision-system.txt` & `receipt-vision-schema.json`
  - `low-stock-alert-system.txt` & `low-stock-alert-schema.json`
- Never hardcode large prompt strings or API keys inside Java classes.

## 2. 4-Layer Anti-Malformed Output Policy
1. **Native Structured Output:**
   - Gemini API: ALWAYS set `generationConfig.responseMimeType = "application/json"`, attach `responseSchema`, and use low temperature (`0.1` for Vision OCR, `0.2` for Low-Stock alerts).
   - OpenRouter: ALWAYS set `response_format` with `type: "json_schema"` and `strict: true`.
2. **Defensive Deserialization:** Deserialize into typed Java `record` DTOs with `BigDecimal` for currency and validate with Jakarta `@Valid`.
3. **Domain & Arithmetic Verification:**
   - **Vision (Feature 1):** Recompute `quantity * unitPrice` vs `lineTotal` and `SUM(lineTotal)` vs `grandTotal`. Flag `LINE_TOTAL_MISMATCH` / `GRAND_TOTAL_MISMATCH` if delta > 1%. Reject invalid/blurry images (`isValidInvoice == false`) with HTTP `422` (`AI_INVALID_DOCUMENT`).
   - **Alerts (Feature 2):** Verify every returned `productId` exists in the input batch (reject hallucinated products) and ensure `suggestedReorderQty >= 0`.
4. **Resilience & Fallback:**
   - Configure explicit timeouts (Vision: `45s`, Alert LLM: `30s`) and max `1` retry for transient network/5xx errors.
   - AI Feature 2 MUST fall back to `RuleBasedAlertFallback` (`isFallback = true`) when the LLM fails, times out, or hits quota limits.

## 3. Human-in-the-Loop & Audit Logging
- **Feature 1 (Vision):** NEVER mutate `products.current_stock` during `/scan`. Persist `raw_ai_response`, `extracted_json`, `matched_preview_json`, `overall_confidence`, token counts, and `latency_ms` in `ai_scan_logs`. Auto-match suppliers (`tax_code` -> `phone` -> `pg_trgm`) and products (`sku`/`barcode` -> `pg_trgm` top 3 candidates). Block confirming the same `scanLogId` twice (`409 INVALID_STATE_TRANSITION`).
- **Feature 2 (Alerts):** Compute all 7-day & 30-day sales velocity metrics deterministically in SQL/Java (`v_product_sales_velocity_30d`) BEFORE calling the LLM. Cache batches in `ai_stock_alerts` (6h TTL) and rate-limit forced refreshes (max 1 per 5 minutes).
