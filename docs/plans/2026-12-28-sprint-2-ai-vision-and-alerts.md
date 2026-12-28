# Sprint 2 — AI Vision Receipt Scanning & AI Low-Stock Alerts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build and verify the complete Sprint 2 deliverable of **SmartStock AI** (Weeks 3–4: `F05`, `F06`, `T11–T19`) — Provider-agnostic AI Gateway (`Gemini 2.5 Flash` primary with native `responseSchema` + `OpenRouter` fallback), AI Feature 1 (Vision OCR invoice scanning with Human-in-the-loop DB matching, Split-View UI, Quick-Create Product integration, confirm/reject & audit logs), and AI Feature 2 (30-day sales velocity analytics, LLM low-stock explanations with 6h caching, 5m refresh rate-limit, mandatory `RuleBasedAlertFallback`, and one-click reorder UI).

**Architecture:** Provider-agnostic `AiProviderClient` abstraction using Spring `RestClient` with externalized prompts and JSON Schemas in `backend/src/main/resources/prompts/`. External AI I/O and file storage execute **strictly outside `@Transactional` DB transactions** so HikariCP connections are never held during 15–45s AI calls. AI Feature 1 persists drafts in `ai_scan_logs` (`JSONB`) and only mutates inventory on explicit human confirmation by delegating to Sprint 1's `StockReceiptService.createReceipt(..., ReceiptSource.AI_SCAN, scanLogId, user)`. AI Feature 2 queries `v_product_sales_velocity_30d`, computes all quantitative metrics deterministically in Java first, validates returned `productId`s against the input batch, persists results in `ai_stock_alerts` (with Flyway `V2` adding `executive_summary` & `target_cover_days`), and degrades gracefully to `RuleBasedAlertFallback`. Frontend integrates `ReceiptScanPage` (`SCR-07` Split-View) reusing Sprint 1's `QuickCreateProductModal` and `LowStockAlertPage` (`SCR-08`) with one-click navigation into `ReceiptCreatePage`.

**Tech Stack:** Java 21 bytecode, Spring Boot 3.4.3 (`RestClient`, Spring Data JPA, Flyway), PostgreSQL 16 (`pg_trgm`, `unaccent`, `JSONB`), Google Gemini API (`gemini-2.5-flash`), OpenRouter API, React 18+, TypeScript (strict), Ant Design 5, Tailwind CSS, TanStack Query, Axios (`FormData` + Blob image fetch).

**Spec:**
- `docs/01-PRD.md` (§3.3 AI Vision HITL, §3.4 AI Low-Stock Analytics formulas)
- `docs/02-DATABASE.sql` (`ai_scan_logs`, `ai_stock_alerts`, `v_product_sales_velocity_30d`)
- `docs/03-ARCHITECTURE.md` (§4 4-layer anti-malformed output, Prompt Templates & Strict JSON Schemas)
- `docs/04-API-SPEC.md` (§2.6 `/api/v1/ai/receipts/*`, §2.7 `/api/v1/ai/stock-alerts/*`)
- `docs/05-SRS.md` (`FR-AIV-01..05`, `UC-01`, `FR-AIA-01..04`, `UC-02`, `NFR-SEC-02`, `NFR-REL-01`)
- `.agents/rules/02-ai-integration.md`

## Global Constraints

- Provider abstraction: route all AI calls through `AiProviderClient` (`GeminiAiClient` default `gemini-2.5-flash`, `OpenRouterAiClient` switchable via `app.ai.provider`). Externalize ALL prompts & JSON Schemas into `backend/src/main/resources/prompts/`. Never log API keys.
- Native Structured Output: Gemini uses `responseMimeType: "application/json"` + `responseSchema` (via `GeminiSchemaAdapter`), temperature `0.1` (Vision) / `0.2` (Alert); OpenRouter uses `response_format: { type: "json_schema", json_schema: { strict: true, schema } }`.
- Transaction boundaries: NEVER hold a `@Transactional` DB transaction open while calling Gemini/OpenRouter APIs or reading/writing external storage.
- AI Feature 1 HITL & File Security: NEVER mutate `products.current_stock` during `/scan`. Validate uploads `<= 10MB` + real magic bytes (`JPEG`, `PNG`, `WEBP`) + UUID storage filename (prevent Path Traversal). Serve images behind JWT auth with `X-Content-Type-Options: nosniff`. Block duplicate confirm (`409 INVALID_STATE_TRANSITION`, locked with `PESSIMISTIC_WRITE`). Flag `LINE_TOTAL_MISMATCH` / `GRAND_TOTAL_MISMATCH` if delta > 1%, `LOW_CONFIDENCE` if `< 0.75`, `PRODUCT_UNMATCHED` if `UNMATCHED`. Invalid/blurry image (`isValidInvoice == false`) -> `422 AI_INVALID_DOCUMENT`.
- AI Feature 2 Compute-First & Resilience: Compute all 7d/30d velocity metrics deterministically via SQL/Java BEFORE calling LLM. Verify every returned `productId` exists in input batch (strip hallucinations) and `suggestedReorderQty >= 0`. Cache batch for 6h TTL; rate-limit `forceRefresh=true` to max 1 per 5 minutes (`429 AI_RATE_LIMITED`). Mandatory `RuleBasedAlertFallback` (`isFallback = true`) when LLM fails, times out, or omits an input product.
- Database migrations: never edit `V1__init_schema.sql`; add `V2__add_ai_alert_batch_metadata.sql` for `executive_summary` & `target_cover_days` on `ai_stock_alerts` and sync `docs/02-DATABASE.sql`.
- Frontend: strict TypeScript (zero `any`), Ant Design 5 + Tailwind CSS, authenticated Blob fetch for `<Image>` preview, VND formatting (`formatVnd()`), reuse `QuickCreateProductModal` from Sprint 1.

## Review Focus

1. **Fake image disguised as `.jpg` or path-traversal filename (`../../etc/passwd.jpg`):** `FileValidator` inspects real magic bytes (rejects text/HTML/EXE with `400 INVALID_FILE_FORMAT`) and `LocalFileStorageService` ignores client filename, storing under `<uuid>.<ext>` inside normalized root dir. -> Pinned in **Task 1** & **Task 2**.
2. **DB transaction held open during slow AI call / double-confirm race:** `AiReceiptScanService.scanReceipt` must NOT be annotated `@Transactional` across the `AiProviderClient` call; `confirmScan` acquires `PESSIMISTIC_WRITE` on `AiScanLog` so confirming twice returns `409 INVALID_STATE_TRANSITION` and never doubles stock. -> Pinned in **Task 2**.
3. **LLM hallucinating a non-existent `productId` or dropping a critical product:** `AiStockAlertService` filters out any `productId` not in the input candidate set and backfills any omitted candidate using `RuleBasedAlertFallback` so no critical low-stock product is silently dropped. -> Pinned in **Task 3**.
4. **LLM failure / timeout / quota exhaustion during live demo:** `AiStockAlertService` catches `BusinessException(AI_PROVIDER_ERROR)` / runtime failures and seamlessly persists + returns `RuleBasedAlertFallback` (`200 OK`, `isFallback: true`) instead of crashing the Alerts page. -> Pinned in **Task 3**.
5. **Authenticated invoice image preview in browser `<img src>`:** Because `/api/v1/ai/receipts/{id}/image` requires `Authorization: Bearer`, a plain `<img src="/api/v1/...">` fails with `401`. Frontend MUST fetch image via `axiosClient` (`responseType: 'blob'`), create an Object URL, and revoke it cleanly on unmount. -> Pinned in **Task 4**.

---

### Task 1: Backend AI Provider Gateway (`GeminiAiClient` + `OpenRouterAiClient`), Externalized Prompts/Schemas & `FileStorageService`

**Files:**
- Create: `backend/src/main/resources/prompts/receipt-vision-system.txt`
- Create: `backend/src/main/resources/prompts/receipt-vision-schema.json`
- Create: `backend/src/main/resources/prompts/low-stock-alert-system.txt`
- Create: `backend/src/main/resources/prompts/low-stock-alert-schema.json`
- Create: `backend/src/main/java/com/smartstock/common/util/FileValidator.java`
- Create: `backend/src/main/java/com/smartstock/common/storage/StorageProperties.java`
- Create: `backend/src/main/java/com/smartstock/common/storage/FileStorageService.java`
- Create: `backend/src/main/java/com/smartstock/common/storage/LocalFileStorageService.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/client/AiProperties.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/client/AiPromptLoader.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/client/GeminiSchemaAdapter.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/client/AiCallResult.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/client/AiProviderClient.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/client/GeminiAiClient.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/client/OpenRouterAiClient.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/client/RoutingAiProviderClient.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/dto/ExtractedInvoiceSchema.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/dto/LowStockAiInput.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/dto/LowStockAiOutputSchema.java`
- Modify: `backend/src/main/resources/application.yml` (add `app.ai.*` and `app.storage.*` config)
- Test: `backend/src/test/java/com/smartstock/common/storage/FileValidatorAndStorageTest.java`
- Test: `backend/src/test/java/com/smartstock/module/ai/client/AiProviderClientsTest.java`

**Interfaces:**
- Produces:
  - `FileValidator.validateInvoiceImage(MultipartFile file)` -> `ValidatedImage(byte[] bytes, String detectedMimeType, String extension, long sizeBytes, String originalFilename)`
  - `FileStorageService`: `String store(byte[] content, String extension)`, `byte[] load(String storagePath)`, `void deleteIfExists(String storagePath)`
  - `AiProviderClient`:
    - `AiCallResult<ExtractedInvoiceSchema> extractInvoiceFromImage(byte[] imageBytes, String mimeType, String userNote)`
    - `AiCallResult<LowStockAiOutputSchema> analyzeLowStock(LowStockAiInput input)`
  - `AiCallResult<T>(T parsed, String rawResponse, String providerName, String modelName, Integer promptTokens, Integer completionTokens, int latencyMs)`

---

### Task 2: Backend AI Feature 1 — Vision Receipt Scanning, Arithmetic Verification, Auto-Matching, Confirm/Reject & Scan Logs

**Files:**
- Create: `backend/src/main/java/com/smartstock/module/ai/entity/AiScanStatus.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/entity/AiScanLog.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/repository/AiScanLogRepository.java`
- Modify: `backend/src/main/java/com/smartstock/module/catalog/repository/SupplierRepository.java` (add exact taxCode/phone & `pg_trgm` fuzzy candidate queries)
- Modify: `backend/src/main/java/com/smartstock/module/catalog/repository/ProductRepository.java` (add exact sku/barcode & `pg_trgm` fuzzy candidate queries)
- Create: `backend/src/main/java/com/smartstock/module/ai/dto/ReceiptScanPreviewResponse.java` (matching `docs/04-API-SPEC.md` §2.6 verbatim)
- Create: `backend/src/main/java/com/smartstock/module/ai/dto/AiReceiptConfirmRequest.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/dto/AiScanLogSummaryResponse.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/service/ReceiptMatchingService.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/service/AiScanLogTxService.java` (short transactional persistence helper so `AiReceiptScanService` NEVER holds a DB TX open during Gemini Vision HTTP call!)
- Create: `backend/src/main/java/com/smartstock/module/ai/service/AiReceiptScanService.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/controller/AiReceiptScanController.java`
- Test: `backend/src/test/java/com/smartstock/module/ai/AiReceiptScanIntegrationTest.java`

**Interfaces:**
- Consumes: `FileValidator`, `FileStorageService`, `AiProviderClient` (Task 1); `StockReceiptService.createReceipt` (Sprint 1 Task 4); `SupplierRepository`, `ProductRepository` (Sprint 1 Task 3)
- Produces:
  - `POST /api/v1/ai/receipts/scan` (`multipart/form-data`: `file`, optional `note`) -> `200` `ApiResponse<ReceiptScanPreviewResponse>` (or `422 AI_INVALID_DOCUMENT`, `400 INVALID_FILE_FORMAT`)
  - `GET /api/v1/ai/receipts/{scanLogId}` -> `200` `ApiResponse<ReceiptScanPreviewResponse>`
  - `GET /api/v1/ai/receipts/{scanLogId}/image` -> raw image bytes + `Content-Type` + `X-Content-Type-Options: nosniff`
  - `POST /api/v1/ai/receipts/{scanLogId}/confirm` -> `201` `ApiResponse<ReceiptResponse>` (blocks 2nd confirm with `409 INVALID_STATE_TRANSITION`)
  - `POST /api/v1/ai/receipts/{scanLogId}/reject` -> `200` `ApiResponse<AiScanLogSummaryResponse>`
  - `GET /api/v1/ai/receipts/logs` -> `200` `ApiResponse<PageResponse<AiScanLogSummaryResponse>>` (`ADMIN` all, `STAFF` own only)

---

### Task 3: Backend AI Feature 2 — 30-Day Sales Velocity Analytics, LLM Alerts, Caching, Rate-Limit & Rule-Based Fallback

**Files:**
- Create: `backend/src/main/resources/db/migration/V2__add_ai_alert_batch_metadata.sql` (adds `executive_summary TEXT` and `target_cover_days INTEGER NOT NULL DEFAULT 14` to `ai_stock_alerts`)
- Modify: `docs/02-DATABASE.sql` (sync `executive_summary` & `target_cover_days` on `ai_stock_alerts`)
- Create: `backend/src/main/java/com/smartstock/module/ai/entity/UrgencyLevel.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/entity/AlertReasonCode.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/entity/AlertStatus.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/entity/AiStockAlert.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/repository/AiStockAlertRepository.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/repository/SalesVelocityQueryRepository.java` (queries `v_product_sales_velocity_30d`)
- Create: `backend/src/main/java/com/smartstock/module/ai/dto/AnalyzeStockAlertsRequest.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/dto/UpdateAlertStatusRequest.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/dto/StockAlertAnalysisResponse.java` (matching `docs/04-API-SPEC.md` §2.7 verbatim)
- Create: `backend/src/main/java/com/smartstock/module/ai/dto/AlertStatusUpdateResponse.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/service/LowStockAnalyticsService.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/service/RuleBasedAlertFallback.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/service/AiStockAlertTxService.java` (short DB TX helper so LLM HTTP call never holds a DB transaction!)
- Create: `backend/src/main/java/com/smartstock/module/ai/service/AiStockAlertService.java`
- Create: `backend/src/main/java/com/smartstock/module/ai/controller/AiStockAlertController.java`
- Test: `backend/src/test/java/com/smartstock/module/ai/LowStockAnalyticsAndFallbackUnitTest.java`
- Test: `backend/src/test/java/com/smartstock/module/ai/AiStockAlertIntegrationTest.java`

**Interfaces:**
- Consumes: `AiProviderClient` (Task 1); `v_product_sales_velocity_30d` (V1); `ProductRepository`, `UserRepository`
- Produces:
  - `GET /api/v1/ai/stock-alerts?status=` -> `200` `ApiResponse<StockAlertAnalysisResponse>`
  - `POST /api/v1/ai/stock-alerts/analyze` -> `200` `ApiResponse<StockAlertAnalysisResponse>` (with 6h cache, 5m forceRefresh rate-limit `429 AI_RATE_LIMITED`, hallucination filter, and `RuleBasedAlertFallback` on AI failure)
  - `PATCH /api/v1/ai/stock-alerts/{alertId}/status` -> `200` `ApiResponse<AlertStatusUpdateResponse>`

---

### Task 4: Frontend AI Feature 1 (Split-View Receipt Scan `SCR-07`) & AI Feature 2 (Low-Stock Alerts `SCR-08`)

**Files:**
- Create: `frontend/src/features/ai-scan/aiScanApi.ts`
- Create: `frontend/src/features/ai-scan/aiScanHelpers.ts`
- Create: `frontend/src/features/ai-scan/ScanUploadDropzone.tsx`
- Create: `frontend/src/features/ai-scan/ReceiptScanPage.tsx` (`SCR-07`: Upload -> Split-View zoom/rotate invoice image + editable draft table, red/amber warnings, inline `QuickCreateProductModal`, Confirm/Reject, plus Scan Logs history tab)
- Create: `frontend/src/features/ai-alerts/aiAlertApi.ts`
- Create: `frontend/src/features/ai-alerts/aiAlertHelpers.ts`
- Create: `frontend/src/features/ai-alerts/LowStockAlertPage.tsx` (`SCR-08`: Executive summary, fallback notice, `targetCoverDays` + Analyze trigger with `429` handling, urgency summary chips, 7d vs 30d velocity comparison, status actions, one-click `"Tạo phiếu nhập"` navigating to `/receipts/new` with prefilled item state)
- Modify: `frontend/src/features/receipts/ReceiptCreatePage.tsx` (accept optional router location state `prefillItems` from AI Alerts so one-click reorder pre-fills the receipt form cleanly!)
- Modify: `frontend/src/app/router.tsx` (wire `/ai-scan` and `/ai-alerts` to the real pages)
- Test: `frontend/src/features/ai-scan/aiScanHelpers.test.ts`
- Test: `frontend/src/features/ai-alerts/aiAlertHelpers.test.ts`

**Interfaces:**
- Consumes: Sprint 1 `axiosClient` (FormData + Blob support), `useAuthStore`, `formatVnd`, `QuickCreateProductModal`, `ReceiptCreatePage`; Sprint 2 Backend `/api/v1/ai/receipts/*` and `/api/v1/ai/stock-alerts/*`.
- Produces: Complete end-to-end Sprint 2 AI Vision & AI Alerts web UI.
