# Sprint 3 — Dashboard, Manual Stock Adjustment, 30-Day Demo Seeder, Production Docker & Cloud Readiness Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build and verify the final Sprint 3 deliverable of **SmartStock AI** (Weeks 5–6: `F07`, `F08`, `T20–T29`) — Role-aware Dashboard (`SCR-02`) with inbound/outbound charts, `ADMIN`-only manual stock adjustment (`POST /api/v1/stock-movements/adjust`), idempotent 30-day realistic retail demo dataset seeder (with sales spikes for AI Feature 2), UI polish & zero console deprecation warnings, multi-stage production Dockerfiles & full 3-service `docker-compose.yml`, Cloud readiness (`CloudinaryFileStorageService`, wildcard CORS, `application-prod.yml`, `vercel.json`), comprehensive `README.md`, `docs/06-DEPLOYMENT.md`, and updated Excel project tracker.

**Architecture:** Extends the existing Spring Boot 3.4.3 Modular Monolith (`inventory` module gains `DashboardController`/`DashboardService` and `POST /api/v1/stock-movements/adjust` delegating through `InventoryCoreService` with `PESSIMISTIC_WRITE` locking) plus an opt-in `DemoDataSeeder` gated by `app.seed.demo-enabled=true` (off in tests and production). Production storage abstracts `LocalFileStorageService` vs `CloudinaryFileStorageService` via `@ConditionalOnProperty(name = "app.storage.provider")`. Frontend adds `DashboardPage` (`Recharts` + Ant Design 5 `Statistic`/Cards) and `StockAdjustmentModal` on `StockMovementLedgerPage`, eliminates all browser console warnings (`InputNumber addonAfter`, React Router v7 future flags, impure `setPage(0)` updaters), and ships inside a multi-stage Nginx container (`client_max_body_size 12m`, SPA fallback, `/api` reverse proxy).

**Tech Stack:** Java 21 bytecode, Spring Boot 3.4.3, Flyway, PostgreSQL 16, React 18+, TypeScript (strict), Ant Design 5, Tailwind CSS, Recharts, TanStack Query, Axios, Docker (Temurin 21 JRE Alpine + Node 20 Alpine + Nginx 1.27 Alpine), Docker Compose, Vercel / Render / Neon / Cloudinary.

**Spec:**
- `docs/01-PRD.md` (§2 RBAC: Dashboard cost valuation hidden from `STAFF`, manual adjustment `ADMIN`-only)
- `docs/03-ARCHITECTURE.md` (§6 Docker Compose 3-service topology)
- `docs/04-API-SPEC.md` (§1 Dashboard summary & §2.5 `POST /api/v1/stock-movements/adjust`)
- `docs/05-SRS.md` (`FR-DASH-01..02`, `FR-MOVE-02`, `NFR-OPS-01..02`, `NFR-SEC-03`)
- `.agents/rules/01-backend-spring.md`, `03-frontend-react.md`, `04-testing-and-git.md`

## Global Constraints

- Exact currency math: `BigDecimal` (`RoundingMode.HALF_UP`, scale 2) on all Dashboard cost valuations and stock adjustments.
- Strict RBAC (`BR-08`, `FR-DASH-01`, `FR-MOVE-02`):
  - `GET /api/v1/dashboard/summary`: `totalInventoryCostValue` AND daily `totalInValue` MUST be `null` for `STAFF` (never leak inventory cost valuation through KPIs or chart series!).
  - `POST /api/v1/stock-movements/adjust`: `ADMIN` ONLY (`@PreAuthorize("hasRole('ADMIN')")` + service check -> `403 FORBIDDEN` for `STAFF`).
- Append-only ledger & Pessimistic locking: Manual adjustment locks `products` via `findAllByIdInOrderByIdAscForUpdate`, enforces `actualStock >= 0`, rejects no-op (`diff == 0` -> `400 VALIDATION_ERROR`), updates `currentStock`, and appends immutable `ADJUSTMENT_IN` / `ADJUSTMENT_OUT` row with `stockAfter = stockBefore + quantityChange`.
- Test & production safety: `DemoDataSeeder` MUST be opt-in (`app.seed.demo-enabled=false` by default in `application.yml`, enabled explicitly in `docker-compose.yml` / `.env.example` for demo, disabled in tests & prod). `DefaultUserSeeder` gated via `app.seed.default-users-enabled` (default `true` locally, `false` in `application-prod.yml`).
- Cloud 512MB RAM & upload safety: Backend Dockerfile runs non-root on `eclipse-temurin:21-jre-alpine` with `-Xmx384m`; Nginx sets `client_max_body_size 12m;`; `CloudinaryFileStorageService` stores invoice images persistently on ephemeral Cloud hosts without extra heavy SDKs.
- Frontend: strict TypeScript (zero `any`), zero browser console deprecation warnings (`InputNumber` `Space.Compact`/`suffix` instead of `addonAfter`; React Router future flags), pure React state updaters under `<StrictMode>`.

## Review Focus

1. **Cost valuation leakage to `STAFF` on Dashboard:** `GET /api/v1/dashboard/summary` must return `totalInventoryCostValue: null` AND `dailyMovements[].totalInValue: null` for `STAFF`, and `DashboardPage` must NOT render the cost valuation card or cost chart toggle for `STAFF`. -> Pinned in **Task 1** & **Task 2**.
2. **Manual stock adjustment concurrency & zero-diff guard:** `POST /api/v1/stock-movements/adjust` must acquire `PESSIMISTIC_WRITE`, reject `actualStock == currentStock` (`400`), reject `actualStock < 0` (`400`), reject inactive product (`409`), and write exact `stockBefore`/`quantityChange`/`stockAfter`. -> Pinned in **Task 1**.
3. **Demo seeder corrupting tests or duplicating on restart:** `DemoDataSeeder` must stay OFF during `.\gradlew.bat test` (so none of the 97+ existing tests break!) and be strictly idempotent when run twice (second run creates 0 duplicate suppliers/products/movements) while maintaining exact `SUM(quantity_change) == current_stock` for every seeded product. -> Pinned in **Task 1**.
4. **Nginx 1MB default upload limit breaking AI Vision 10MB invoice upload:** Default Nginx `client_max_body_size` is `1m`, which causes `413 Request Entity Too Large` on smartphone invoice photos! `frontend/nginx.conf` MUST set `client_max_body_size 12m;`. -> Pinned in **Task 3**.
5. **Cloud deployment secret & CORS traps:** `SecurityConfig` must use `setAllowedOriginPatterns` (supporting `https://*.vercel.app`) and `application-prod.yml` must require explicit `JWT_SECRET` without weak default fallback. -> Pinned in **Task 3**.

---

### Task 1: Backend Dashboard Summary API, Manual Stock Adjustment (`ADMIN`) & 30-Day Demo Data Seeder

**Files:**
- Create: `backend/src/main/java/com/smartstock/module/inventory/dto/DashboardSummaryResponse.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/dto/StockAdjustmentRequest.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/service/DashboardService.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/controller/DashboardController.java`
- Modify: `backend/src/main/java/com/smartstock/module/inventory/service/StockMovementService.java` (add `adjustStock(StockAdjustmentRequest, UserPrincipal)`)
- Modify: `backend/src/main/java/com/smartstock/module/inventory/controller/StockMovementController.java` (add `POST /api/v1/stock-movements/adjust`)
- Modify: `backend/src/main/java/com/smartstock/module/auth/service/DefaultUserSeeder.java` (add `@ConditionalOnProperty(name = "app.seed.default-users-enabled", havingValue = "true", matchIfMissing = true)`)
- Create: `backend/src/main/java/com/smartstock/common/config/DemoDataSeeder.java` (`@ConditionalOnProperty(name = "app.seed.demo-enabled", havingValue = "true", matchIfMissing = false)`)
- Modify: `backend/src/main/resources/application.yml` (add `app.seed.default-users-enabled` & `app.seed.demo-enabled`)
- Test: `backend/src/test/java/com/smartstock/module/inventory/DashboardAndAdjustmentIntegrationTest.java`

---

### Task 2: Frontend Dashboard (`SCR-02`), Manual Stock Adjustment Modal (`SCR-09`) & UI Polish

**Files:**
- Modify: `frontend/package.json` (add `recharts`)
- Create: `frontend/src/features/dashboard/dashboardApi.ts`
- Create: `frontend/src/features/dashboard/dashboardHelpers.ts`
- Create: `frontend/src/features/dashboard/DashboardPage.tsx` (`SCR-02`)
- Create: `frontend/src/features/movements/StockAdjustmentModal.tsx` (`ADMIN`-only modal on `SCR-09`)
- Modify: `frontend/src/features/movements/movementApi.ts` (add `adjustStock`)
- Modify: `frontend/src/features/movements/StockMovementLedgerPage.tsx` (add Admin "Điều chỉnh kiểm kê" button + modal)
- Modify: `frontend/src/app/router.tsx` (wire `/dashboard` & default `/` -> `/dashboard`, enable React Router v7 future flags)
- Modify: `frontend/src/features/receipts/ReceiptCreatePage.tsx` (replace deprecated `InputNumber addonAfter` with `Space.Compact` / `suffix`)
- Modify: `frontend/src/features/issues/IssueCreatePage.tsx`, `frontend/src/features/products/ProductFormModal.tsx`, `frontend/src/features/products/QuickCreateProductModal.tsx`, `frontend/src/features/ai-scan/ReceiptScanPage.tsx` (replace any deprecated `InputNumber addonAfter` occurrences)
- Modify: `frontend/src/features/products/ProductListPage.tsx`, `SupplierListPage.tsx`, `ReceiptListPage.tsx`, `IssueListPage.tsx` (fix impure `setPage(0)` inside state updaters)
- Test: `frontend/src/features/dashboard/dashboardHelpers.test.ts`

---

### Task 3: Production Containerization (`Dockerfile`s, Full `docker-compose.yml`), `CloudinaryFileStorageService` & Cloud Hardening

**Files:**
- Create: `backend/Dockerfile` (multi-stage Temurin 21 JDK -> JRE Alpine, non-root, `-Xmx384m`, `/actuator/health` healthcheck)
- Create: `backend/.dockerignore`
- Create: `frontend/Dockerfile` (multi-stage Node 20 Alpine -> Nginx 1.27 Alpine)
- Create: `frontend/.dockerignore`
- Create: `frontend/nginx.conf` (`client_max_body_size 12m`, SPA fallback, `/api/` & `/actuator/health` proxy to `backend:8080`, gzip)
- Create: `frontend/vercel.json` (SPA rewrite for Vercel deploy)
- Modify: `docker-compose.yml` (full 3-service stack: `postgres`, `backend`, `frontend` + `uploads_data` volume)
- Modify: `.env.example` (add `APP_SEED_DEMO_ENABLED`, `APP_SEED_DEFAULT_USERS_ENABLED`, `CLOUDINARY_*`, `FRONTEND_PORT`)
- Create: `backend/src/main/resources/application-prod.yml`
- Modify: `backend/src/main/java/com/smartstock/common/security/SecurityConfig.java` (`setAllowedOriginPatterns` + expanded `allowedHeaders`)
- Modify: `backend/src/main/java/com/smartstock/common/storage/StorageProperties.java` (add Cloudinary properties with secret redaction in `toString()`)
- Modify: `backend/src/main/java/com/smartstock/common/storage/LocalFileStorageService.java` (`@ConditionalOnProperty(name = "app.storage.provider", havingValue = "LOCAL", matchIfMissing = true)`)
- Create: `backend/src/main/java/com/smartstock/common/storage/CloudinaryFileStorageService.java` (`@ConditionalOnProperty(name = "app.storage.provider", havingValue = "CLOUDINARY")`, pure Spring `RestClient` + SHA-1 signature, zero extra SDKs)
- Test: `backend/src/test/java/com/smartstock/common/storage/CloudinaryFileStorageServiceTest.java`

---

### Task 4: Comprehensive `README.md`, Cloud Deployment Guide (`docs/06-DEPLOYMENT.md`), Excel Plan Sync & Final Verification

**Files:**
- Create: `README.md` (Vietnamese showcase README: architecture, features, 1-command Docker Compose, local dev, demo accounts, env table, test coverage, Cloud deploy links)
- Create: `docs/06-DEPLOYMENT.md` (step-by-step Neon/Supabase + Render + Cloudinary + Vercel Cloud deployment guide + smoke test checklist)
- Modify: `docs/Ke-Hoach-Du-An-SmartStock-AI-6-Tuan.xlsx` (update GitHub repo URL `https://github.com/Vanh48420389/smartstock-ai` & completed task statuses for Sprints 1–3)
