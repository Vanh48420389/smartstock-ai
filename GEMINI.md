---
description: Core workspace rules, fixed tech stack, and non-negotiable business invariants for SmartStock AI
---

# SmartStock AI — Project Workspace Rules

## 1. Project Context & Source of Truth
- **Project:** SmartStock AI — Retail Warehouse Management System with AI (Vision + LLM).
- **Timeline:** 6 weeks (3 Sprints × 2 weeks, 20h/week). Avoid scope creep outside the approved docs.
- **Source of Truth (`/docs`):** Before modifying database schema, REST endpoints, AI prompts/schemas, or business logic, always align with:
  - `docs/01-PRD.md` (business flows & RBAC)
  - `docs/02-DATABASE.sql` (PostgreSQL 16 DDL)
  - `docs/03-ARCHITECTURE.md` (folder layout, API wrapper, AI Prompts & JSON Schemas)
  - `docs/04-API-SPEC.md` (REST API contracts)
  - `docs/05-SRS.md` (IEEE 830 FR/NFR & RTM)
- If a code change requires changing any contract/schema, update the corresponding `/docs` file to keep docs and code in sync.

## 2. Fixed Tech Stack (Do Not Deviate)
- **Backend:** Java 21, Spring Boot 3.x (Gradle Kotlin DSL), Spring Data JPA, Spring Security JWT, Flyway.
- **AI Integration:** Google Gemini API (`gemini-2.5-flash` primary with Native Structured Output `responseSchema`) + OpenRouter fallback via `AiProviderClient`.
- **Frontend:** React + TypeScript + Vite + Ant Design 5 + Tailwind CSS + TanStack Query + Axios.
- **Database & Infra:** PostgreSQL 16 (`pg_trgm`, `unaccent`), Docker Compose (local), Cloud Deploy (Render/Railway/VPS + Vercel).

## 3. Non-Negotiable Business Invariants
1. **Exact Currency Math (`DECIMAL` / `BigDecimal`):** NEVER use `float` or `double` for prices or totals. Always use `DECIMAL(15, 2)` in PostgreSQL and `BigDecimal` (`RoundingMode.HALF_UP`) in Java. Backend ALWAYS recomputes `lineTotal` and `totalAmount`.
2. **Zero Negative Stock (3-Layer Defense):**
   - Aggregate duplicate `productId` lines within a document first.
   - Inside `@Transactional`, lock `products` rows with `PESSIMISTIC_WRITE` ordered by `product_id ASC` (deadlock prevention).
   - Database enforces `CHECK (current_stock >= 0)`. Insufficient stock MUST rollback and return HTTP `409` (`INSUFFICIENT_STOCK`).
3. **Append-Only Inventory Ledger:** `products.current_stock` MUST NEVER be modified directly via Product CRUD APIs. Every stock change must create an immutable `stock_movements` row (`stock_after = stock_before + quantity_change`). Never `UPDATE` or `DELETE` `stock_movements` rows; cancellations create compensating entries (`CANCEL_RECEIPT`, `CANCEL_ISSUE`).
4. **Soft Delete Master Data:** Never hard-delete `products` or `suppliers`; set `is_active = false` to preserve audit history.
5. **AI Safety & Human-in-the-Loop (HITL):**
   - **AI Vision (Feature 1)** MUST NEVER automatically increase inventory. It only produces a draft in `ai_scan_logs` (`EXTRACTED`); stock changes only after explicit human confirmation (`POST /api/v1/ai/receipts/{id}/confirm`), at most once per scan log.
   - **AI Alerts (Feature 2)** follows *Compute First, Explain Second*: Backend calculates all 30-day sales velocity metrics accurately via SQL/Java; LLM only explains and suggests reorder quantities under a strict JSON Schema, with a mandatory `RuleBasedAlertFallback`.
6. **Strict RBAC (`ADMIN` vs `STAFF`):**
   - `STAFF` MUST NOT edit product `import_price`, `sell_price`, `min_stock_threshold`, soft-delete products/suppliers, cancel `CONFIRMED` receipts/issues, adjust inventory, manage users, or see total inventory cost value on Dashboard.

## 4. Security & Secrets Hygiene
- NEVER commit `.env`, API keys (`GEMINI_API_KEY`, `OPENROUTER_API_KEY`), or `JWT_SECRET` into source files or Git. Maintain `.env.example` with placeholder values only.
- NEVER call AI providers directly from the Frontend; all AI traffic routes through the Backend.
- Validate uploaded invoice images by both file size (`<= 10MB`) and actual file magic bytes (`JPEG`, `PNG`, `WEBP`), storing files under sanitized UUID filenames.
