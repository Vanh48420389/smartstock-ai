---
trigger: model_decision
description: Apply when writing tests, verifying Sprint deliverables, configuring Docker Compose / Cloud deployment, or making Git commits
---

# Testing, DevOps & Sprint Execution Rules

## 1. Mandatory Verification Before Marking a Feature Done
- **Inventory Concurrency Test (`NFR-INT-01`):** Must include an automated multi-threaded integration test (e.g., 20 concurrent threads issuing quantity `1` against a product with `current_stock = 5`) proving exactly `5` succeed (`201`), `15` fail with `409 INSUFFICIENT_STOCK`, final stock is `0`, and zero deadlocks occur.
- **RBAC Tests:** Verify `STAFF` receives `403 FORBIDDEN` on Admin-only endpoints (price/threshold updates, soft delete, confirmed receipt/issue cancellation, stock adjustment, user management).
- **AI Unit Tests:** Test JSON Schema deserialization, arithmetic mismatch detection (`LINE_TOTAL_MISMATCH`), `productId` hallucination filtering, `422 AI_INVALID_DOCUMENT` handling, duplicate confirm prevention (`409`), and `RuleBasedAlertFallback` when the AI client throws/times out.
- Never claim a task is complete without running the relevant build/test command (`./gradlew test`, `npm run build`, etc.) and confirming it passes.

## 2. Docker Compose & Cloud Deployment Standards
- `docker-compose.yml` must define healthchecks on `postgres:16-alpine` and configure `backend` with `depends_on: { postgres: { condition: service_healthy } }`.
- Backend `Dockerfile` must use multi-stage builds (Gradle build -> Eclipse Temurin 21 JRE Alpine) with memory flags suitable for 512MB Cloud tiers (`-Xmx384m`).
- Frontend `Dockerfile` must use multi-stage builds (Node 20 -> Nginx Alpine) with SPA fallback (`try_files $uri /index.html`).
- Keep `.env.example` synchronized whenever new environment variables are introduced (`DB_*`, `JWT_SECRET`, `APP_AI_PROVIDER`, `GEMINI_API_KEY`, `OPENROUTER_API_KEY`, `STORAGE_*`, `CORS_ALLOWED_ORIGINS`).

## 3. Sprint, Superpowers Workflow & Git Discipline
- Work strictly within the active Sprint scope in `docs/Ke-Hoach-Du-An-SmartStock-AI-6-Tuan.xlsx` (Sprint 1: Core & Auth, Sprint 2: AI Vision & AI Alerts, Sprint 3: Dashboard, QA, Docker & Cloud Deploy).
- **Superpowers Integration (Windows + Docker):** Always treat `docs/01-PRD.md` through `docs/05-SRS.md` as the single source of truth when running `brainstorming` or `writing-plans` (store Sprint implementation plans in `docs/plans/`). For this solo Windows + Docker Compose repo, prefer standard feature branches (`sprint-1`, `feature/*`) over extra `git worktree` checkouts to avoid Docker/PostgreSQL port collisions; apply `test-driven-development`, `systematic-debugging`, and `verification-before-completion` rigorously on core inventory and AI modules.
- Use clear Conventional Commit messages (e.g., `feat(inventory): add pessimistic lock for stock issues`, `feat(ai): implement gemini vision receipt scanner`, `test(inventory): add concurrent stock-out integration test`).
- Never commit build artifacts (`backend/build/`, `frontend/dist/`, `node_modules/`), uploaded test images (`uploads/`), or `.env` files.
