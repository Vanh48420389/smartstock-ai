# Sprint 1 — Core Infrastructure, Auth JWT, Catalog & Inventory Engine Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build and verify the complete Sprint 1 deliverable of **SmartStock AI** (Weeks 1–2: `F01–F04`, `T02–T10`) — Dockerized PostgreSQL 16 + Flyway schema, Spring Boot 3 REST API with JWT RBAC (`ADMIN`/`STAFF`), Product & Supplier CRUD, ACID Stock Receipts / Stock Issues with 3-layer zero-negative-stock protection and append-only `stock_movements` ledger, plus React + TypeScript + Ant Design 5 + Tailwind CSS UI for all Sprint 1 screens.

**Architecture:** Modular Monolith Spring Boot 3.4.x backend (`com.smartstock.common.*`, `com.smartstock.module.{auth,catalog,inventory}.*`) backed by PostgreSQL 16 (`pg_trgm`, `unaccent`, `DECIMAL(15,2)`, `CHECK >= 0`, sequences) managed by Flyway (`ddl-auto=validate`, `open-in-view=false`). All stock mutations flow through a single transactional `InventoryCoreService` that aggregates duplicate lines and acquires `PESSIMISTIC_WRITE` row locks ordered by `product_id ASC`. Frontend is a feature-sliced React + TypeScript + Vite SPA using Ant Design 5 for data/form UI, Tailwind CSS (preflight disabled) for layout, TanStack Query for server state, and a centralized Axios client with automatic JWT refresh.

**Tech Stack:** Java 21 bytecode (compatible with local JDK 23.0.1 and Docker Temurin 21), Spring Boot 3.4.x (Gradle 8.11.1 Kotlin DSL wrapper), Spring Data JPA, Spring Security 6, JJWT 0.12.x, Flyway, PostgreSQL 16, Testcontainers/PostgreSQL, React 18+, TypeScript (strict), Vite, Ant Design 5, Tailwind CSS, TanStack Query, Axios, Docker Compose.

**Spec:**
- `docs/01-PRD.md` (RBAC matrix, Receipt/Issue flows, 3-layer negative stock defense)
- `docs/02-DATABASE.sql` (PostgreSQL 16 DDL + `seq_stock_receipt_code` / `seq_stock_issue_code`)
- `docs/03-ARCHITECTURE.md` (Folder layout, `ApiResponse<T>` / `PageResponse<T>`, error codes)
- `docs/04-API-SPEC.md` (Exact REST contracts for `/auth`, `/users`, `/suppliers`, `/products`, `/stock-receipts`, `/stock-issues`, `/stock-movements`)
- `docs/05-SRS.md` (`FR-AUTH`, `FR-PROD`, `FR-SUPP`, `FR-RECV`, `FR-ISSU`, `FR-MOVE`, `NFR-INT-01`, `NFR-SEC-01`)

## Global Constraints

- Exact currency math: `DECIMAL(15, 2)` in PostgreSQL and `BigDecimal` (`RoundingMode.HALF_UP`) in Java; Backend ALWAYS recomputes `lineTotal` and `totalAmount`.
- Zero negative stock: aggregate duplicate `productId` lines -> lock `products` via `PESSIMISTIC_WRITE` ordered by `id ASC` inside `@Transactional(rollbackFor = Exception.class)` -> DB `CHECK (current_stock >= 0)`.
- Append-only `stock_movements`: never `UPDATE` or `DELETE` rows; `products.current_stock` is never editable via Product CRUD APIs.
- Spring Boot 3 discipline: constructor injection only, `jakarta.*` only, `spring.jpa.open-in-view=false`, `spring.jpa.hibernate.ddl-auto=validate`, no Lombok `@Data` on `@Entity`, no entities exposed in controllers, pagination capped at `size <= 100` with whitelisted sort fields.
- Security: `BCrypt` strength >= 10, distinct `ACCESS` (60m) vs `REFRESH` (7d) JWT claims, custom JSON `401`/`403` security handlers, check `user.isActive == true` on every authenticated request, never commit `.env` or secrets.
- Frontend: strict TypeScript (no `any`), Ant Design 5 + Tailwind CSS with Tailwind `preflight: false`, VND formatting (`150.000 ₫`), consult `.agents/skills/ui-ux-pro-max` and `.agents/skills/design-system` for theme/tokens, hide Admin-only UI for `STAFF`.
- Local toolchain compatibility: target Java 21 bytecode (`sourceCompatibility = JavaVersion.VERSION_21`, `targetCompatibility = JavaVersion.VERSION_21`) using Gradle 8.11.1+ wrapper so builds run cleanly on both local JDK 23.0.1 and Docker Eclipse Temurin 21.
- Solo Windows + Docker workflow: work on branch `sprint-1` (do not create extra `git worktree` checkouts).

## Review Focus

1. **Duplicate `productId` within a single stock issue:** A receipt or issue payload submits two lines referencing the same `productId` (e.g., qty `4` + qty `3` when `current_stock = 5`). System MUST aggregate to qty `7` before stock check and reject with `409 INSUFFICIENT_STOCK` instead of checking `4 <= 5` and `3 <= 5` separately. -> Pinned in **Task 4**.
2. **Refresh token misused as Bearer access token:** A client sends a valid `refreshToken` in `Authorization: Bearer <refreshToken>` to `GET /api/v1/products`. System MUST reject with `401 UNAUTHORIZED` (`tokenType != ACCESS`). -> Pinned in **Task 2**.
3. **Deactivated `STAFF` account with unexpired JWT:** Admin sets `is_active = false` on a staff user whose `accessToken` has not yet expired. The very next API request using that token MUST be rejected with `401 UNAUTHORIZED`. -> Pinned in **Task 2**.
4. **Deadlock & negative stock under concurrent outbound requests (`NFR-INT-01`):** 20 concurrent threads issue qty `1` against a product with `current_stock = 5`, plus concurrent cross-order pairs `(productA, productB)` and `(productB, productA)`. Exactly `5` succeed (`201`), `15` fail with `409 INSUFFICIENT_STOCK`, final stock is `0`, and zero deadlocks occur. -> Pinned in **Task 4**.
5. **Malicious/invalid pagination & sort parameters:** Client requests `GET /api/v1/products?size=99999&sort=nonExistentField,desc`. System MUST clamp `size` to `100` and fall back/reject invalid sort property cleanly without throwing HTTP `500`. -> Pinned in **Task 3**.

---

## File Structure Overview

- **Root:** `.gitignore`, `.env.example`, `docker-compose.yml` (PostgreSQL 16 service with healthcheck)
- **Backend (`backend/`):**
  - `build.gradle.kts`, `settings.gradle.kts`, `gradlew`, `gradlew.bat`, `gradle/wrapper/*`
  - `src/main/resources/application.yml`, `src/main/resources/db/migration/V1__init_schema.sql`
  - `src/main/java/com/smartstock/SmartStockApplication.java`
  - `src/main/java/com/smartstock/common/{api,exception,security,config,util}/*`
  - `src/main/java/com/smartstock/module/auth/{controller,service,entity,repository,dto}/*`
  - `src/main/java/com/smartstock/module/catalog/{controller,service,entity,repository,dto}/*`
  - `src/main/java/com/smartstock/module/inventory/{controller,service,entity,repository,dto}/*`
  - `src/test/java/com/smartstock/**`
- **Frontend (`frontend/`):**
  - `package.json`, `tsconfig.json`, `vite.config.ts`, `tailwind.config.js`, `postcss.config.js`, `index.html`, `.env.example`
  - `src/app/{router.tsx,queryClient.ts,authStore.ts,theme.ts}`
  - `src/shared/{api/axiosClient.ts,types/api.ts,components/*,utils/format.ts}`
  - `src/features/{auth,products,suppliers,receipts,issues,movements}/*`

---

### Task 1: Repository Init, Docker Compose (PostgreSQL 16), Backend Gradle Skeleton & Common API Infrastructure

**Files:**
- Create: `.gitignore`
- Create: `.env.example`
- Create: `docker-compose.yml`
- Create: `backend/settings.gradle.kts`
- Create: `backend/build.gradle.kts`
- Create: `backend/gradlew`, `backend/gradlew.bat`, `backend/gradle/wrapper/gradle-wrapper.properties`, `backend/gradle/wrapper/gradle-wrapper.jar`
- Create: `backend/src/main/resources/application.yml`
- Create: `backend/src/main/resources/db/migration/V1__init_schema.sql`
- Create: `backend/src/main/java/com/smartstock/SmartStockApplication.java`
- Create: `backend/src/main/java/com/smartstock/common/api/ApiResponse.java`
- Create: `backend/src/main/java/com/smartstock/common/api/PageResponse.java`
- Create: `backend/src/main/java/com/smartstock/common/api/FieldErrorDetail.java`
- Create: `backend/src/main/java/com/smartstock/common/exception/ErrorCode.java`
- Create: `backend/src/main/java/com/smartstock/common/exception/BusinessException.java`
- Create: `backend/src/main/java/com/smartstock/common/exception/InsufficientStockException.java`
- Create: `backend/src/main/java/com/smartstock/common/exception/GlobalExceptionHandler.java`
- Create: `backend/src/main/java/com/smartstock/common/config/TraceIdFilter.java`
- Create: `backend/src/main/java/com/smartstock/common/util/PaginationUtils.java`
- Test: `backend/src/test/java/com/smartstock/SmartStockContextIntegrationTest.java`

**Interfaces:**
- Produces:
  - `ApiResponse.ok(T data, String message)` and `ApiResponse.error(String code, String message, List<FieldErrorDetail> errors)` with `traceId` from MDC
  - `PageResponse.from(Page<T> page)`
  - `ErrorCode` enum matching all 11 error codes in `docs/03-ARCHITECTURE.md`
  - `BusinessException(ErrorCode code, String message)` and `InsufficientStockException(List<StockShortfall> shortfalls)`
  - `PaginationUtils.buildPageable(int page, int size, String sort, Set<String> allowedSortFields, String defaultSort)` (clamps `size` to `1..100`)

- [ ] **Step 1: Initialize Git repo on branch `sprint-1` with `.gitignore` and `.env.example`**
  - `.gitignore` excludes `.env`, `backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/`, `uploads/`, `.idea/`, `*.log`.
  - `.env.example` documents `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `APP_AI_PROVIDER=GEMINI`, `GEMINI_API_KEY`, `OPENROUTER_API_KEY`, `CORS_ALLOWED_ORIGINS=http://localhost:5173`.
- [ ] **Step 2: Create `docker-compose.yml` for local PostgreSQL 16**
  - Service `postgres` using `postgres:16-alpine`, port `5432:5432`, volume `pg_data`, healthcheck `pg_isready -U ${DB_USER:-smartstock} -d ${DB_NAME:-smartstock}`.
  - Start container and verify healthy: `docker compose up -d postgres` -> `docker compose ps` shows `(healthy)`.
- [ ] **Step 3: Bootstrap Gradle 8.11.1 Kotlin DSL backend project & Flyway `V1__init_schema.sql`**
  - `build.gradle.kts`: Spring Boot `3.4.3`, Java 21 source/target compatibility, dependencies: `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-security`, `spring-boot-starter-validation`, `spring-boot-starter-actuator`, `flyway-core`, `flyway-database-postgresql`, `postgresql`, `jjwt-api/impl/jackson` (`0.12.6`), `spring-boot-starter-test`, `spring-security-test`.
  - Copy `docs/02-DATABASE.sql` verbatim into `backend/src/main/resources/db/migration/V1__init_schema.sql`.
  - `application.yml`: `spring.jpa.hibernate.ddl-auto=validate`, `spring.jpa.open-in-view=false`, `management.endpoints.web.exposure.include=health`, Jackson ISO-8601 dates, multipart max file size `10MB`.
- [ ] **Step 4: Write failing context & migration smoke test**
  - `SmartStockContextIntegrationTest`: boots Spring context against PostgreSQL, asserts Flyway migrated V1 cleanly (all 10 tables + `v_product_sales_velocity_30d` + 2 sequences exist) and `GET /actuator/health` returns `200 {"status":"UP"}`.
- [ ] **Step 5: Run test to verify it fails before `SmartStockApplication` & common classes exist**
  - Run: `.\gradlew.bat test --tests com.smartstock.SmartStockContextIntegrationTest` -> Expected: FAIL (missing classes).
- [ ] **Step 6: Implement `SmartStockApplication`, `ApiResponse`, `PageResponse`, `ErrorCode`, `BusinessException`, `InsufficientStockException`, `GlobalExceptionHandler`, `TraceIdFilter`, `PaginationUtils`**
- [ ] **Step 7: Run smoke test and verify PASS**
  - Run: `.\gradlew.bat test --tests com.smartstock.SmartStockContextIntegrationTest` -> Expected: PASS (Flyway V1 validated, `/actuator/health` = UP).
- [ ] **Step 8: Commit**
  - `git commit -m "chore(init): scaffold spring boot 3 backend, docker postgres 16, flyway v1, and common api wrapper"`

---

### Task 2: Backend Auth JWT, Spring Security 6 RBAC & User Management

**Files:**
- Create: `backend/src/main/java/com/smartstock/module/auth/entity/Role.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/entity/User.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/repository/UserRepository.java`
- Create: `backend/src/main/java/com/smartstock/common/security/UserPrincipal.java`
- Create: `backend/src/main/java/com/smartstock/common/security/JwtProperties.java`
- Create: `backend/src/main/java/com/smartstock/common/security/JwtTokenProvider.java`
- Create: `backend/src/main/java/com/smartstock/common/security/JwtAuthenticationFilter.java`
- Create: `backend/src/main/java/com/smartstock/common/security/RestAuthenticationEntryPoint.java`
- Create: `backend/src/main/java/com/smartstock/common/security/RestAccessDeniedHandler.java`
- Create: `backend/src/main/java/com/smartstock/common/security/SecurityConfig.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/dto/LoginRequest.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/dto/RefreshTokenRequest.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/dto/TokenResponse.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/dto/UserDto.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/dto/CreateUserRequest.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/dto/UpdateUserStatusRequest.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/service/AuthService.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/service/UserAdminService.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/service/DefaultUserSeeder.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/controller/AuthController.java`
- Create: `backend/src/main/java/com/smartstock/module/auth/controller/UserAdminController.java`
- Test: `backend/src/test/java/com/smartstock/module/auth/AuthAndRbacIntegrationTest.java`

**Interfaces:**
- Consumes: `ApiResponse`, `PageResponse`, `ErrorCode`, `BusinessException`, `PaginationUtils` from Task 1
- Produces:
  - `UserPrincipal` (implements `UserDetails`, exposes `getId()`, `getRole()`, `getFullName()`)
  - `Role` enum (`ADMIN`, `STAFF`)
  - `SecurityConfig` securing `/api/v1/**` with `@EnableMethodSecurity`, permitting `/api/v1/auth/login`, `/api/v1/auth/refresh`, `/actuator/health`
  - Endpoints: `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `GET /api/v1/auth/me`, `GET /api/v1/users`, `POST /api/v1/users`, `PATCH /api/v1/users/{id}/status`

- [ ] **Step 1: Write failing integration tests in `AuthAndRbacIntegrationTest`**
  - `login_validAdmin_returnsAccessAndRefreshTokens()`: asserts `200`, `data.accessToken`, `data.refreshToken`, `data.user.role == "ADMIN"`.
  - `login_invalidPassword_returns401Unauthorized()`: asserts `401` and `code == "UNAUTHORIZED"`.
  - `refreshToken_usedAsBearerOnProtectedEndpoint_returns401()` *(Review Focus #2)*: sends `refreshToken` in `Authorization: Bearer` to `GET /api/v1/auth/me`, asserts `401`.
  - `refreshEndpoint_validRefreshToken_returnsNewTokenPair()`: asserts `200` and new `accessToken`.
  - `staff_accessingAdminUsersEndpoint_returns403Forbidden()`: asserts `403` and `code == "FORBIDDEN"`.
  - `deactivatedStaff_existingAccessToken_immediatelyReturns401()` *(Review Focus #3)*: Admin calls `PATCH /api/v1/users/{staffId}/status` (`isActive: false`), then Staff calls `GET /api/v1/auth/me` with previously valid `accessToken` -> asserts `401`.
- [ ] **Step 2: Run test to verify it fails**
  - Run: `.\gradlew.bat test --tests com.smartstock.module.auth.AuthAndRbacIntegrationTest` -> Expected: FAIL.
- [ ] **Step 3: Implement `User`, `UserRepository`, JWT provider/filter (`tokenType` claim `"ACCESS"` vs `"REFRESH"` + DB `isActive` check), custom 401/403 JSON handlers, and `SecurityConfig`**
- [ ] **Step 4: Implement `AuthService`, `UserAdminService`, `DefaultUserSeeder` (idempotent dev seed: `admin`/`Admin@123`, `staff`/`Staff@123`), `AuthController`, `UserAdminController`**
- [ ] **Step 5: Run tests and verify PASS**
  - Run: `.\gradlew.bat test --tests com.smartstock.module.auth.AuthAndRbacIntegrationTest` -> Expected: PASS (all 6 tests green).
- [ ] **Step 6: Commit**
  - `git commit -m "feat(auth): implement jwt access/refresh authentication, rbac, and admin user management"`

---

### Task 3: Backend Catalog Module — Suppliers & Products (CRUD, Soft Delete, `pg_trgm`, RBAC)

**Files:**
- Create: `backend/src/main/java/com/smartstock/module/catalog/entity/Supplier.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/entity/Product.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/repository/SupplierRepository.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/repository/ProductRepository.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/dto/SupplierRequest.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/dto/SupplierResponse.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/dto/ProductCreateRequest.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/dto/ProductUpdateRequest.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/dto/ProductResponse.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/service/SupplierService.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/service/ProductService.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/controller/SupplierController.java`
- Create: `backend/src/main/java/com/smartstock/module/catalog/controller/ProductController.java`
- Test: `backend/src/test/java/com/smartstock/module/catalog/CatalogIntegrationTest.java`

**Interfaces:**
- Consumes: `UserPrincipal`, `Role`, `ApiResponse`, `PageResponse`, `PaginationUtils` from Tasks 1–2
- Produces:
  - `ProductRepository.findAllByIdInOrderByIdAscForUpdate(List<Long> ids)` (`@Lock(LockModeType.PESSIMISTIC_WRITE)`) — consumed by Task 4
  - `Product` entity (`@Version`, `BigDecimal importPrice`, `BigDecimal sellPrice`, `Integer currentStock`, `Integer minStockThreshold`, `Boolean isActive`)
  - `Supplier` entity (`code`, `name`, `phone`, `taxCode`, `isActive`)
  - Endpoints: `/api/v1/suppliers` (`GET`, `POST`, `PUT /{id}`, `DELETE /{id}`) and `/api/v1/products` (`GET`, `GET /{id}`, `POST`, `PUT /{id}`, `DELETE /{id}`)

- [ ] **Step 1: Write failing integration tests in `CatalogIntegrationTest`**
  - `product_createNormalizesSkuAndStartsAtZeroStock()`: creates `aqua-500ml`, asserts `201`, `sku == "AQUA-500ML"`, `currentStock == 0`, `importPrice == 3500.00`.
  - `product_duplicateSku_returns409DuplicateResource()`: asserts `409` and `code == "DUPLICATE_RESOURCE"`.
  - `product_staffCannotUpdatePricesOrThreshold_returns403()`: `STAFF` sends `PUT /api/v1/products/{id}` changing `sellPrice` -> asserts `403 FORBIDDEN`; changing only `name`/`unit` -> asserts `200`.
  - `product_softDeleteSetsInactiveAndHidesFromDefaultList()`: `ADMIN` calls `DELETE`, asserts `isActive == false` in DB; `STAFF` calling `DELETE` -> `403`.
  - `product_searchWithKeywordAndLowStockFilter_andSafePagination()` *(Review Focus #5)*: queries `?keyword=aqua&lowStockOnly=true&size=99999&sort=invalidField,desc` -> asserts `200`, `data.size == 100`, no HTTP `500`.
  - `supplier_crudAndRbac()`: `STAFF` can create (`201`) and list (`200`), receives `403` on `PUT`/`DELETE`; `ADMIN` can update and soft-delete.
- [ ] **Step 2: Run test to verify it fails**
  - Run: `.\gradlew.bat test --tests com.smartstock.module.catalog.CatalogIntegrationTest` -> Expected: FAIL.
- [ ] **Step 3: Implement `Supplier` & `Product` entities, repositories (including `findAllByIdInOrderByIdAscForUpdate` and parameterized search queries), DTOs, services, and controllers**
- [ ] **Step 4: Run tests and verify PASS**
  - Run: `.\gradlew.bat test --tests com.smartstock.module.catalog.CatalogIntegrationTest` -> Expected: PASS.
- [ ] **Step 5: Commit**
  - `git commit -m "feat(catalog): implement product and supplier crud with soft delete, pg_trgm search, and rbac"`

---

### Task 4: Backend Core Inventory Engine — Receipts, Issues, 3-Layer Zero Negative Stock & Stock Movements Ledger

**Files:**
- Create: `backend/src/main/java/com/smartstock/module/inventory/entity/DocumentStatus.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/entity/ReceiptSource.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/entity/IssueType.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/entity/MovementType.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/entity/ReferenceType.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/entity/StockReceipt.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/entity/StockReceiptItem.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/entity/StockIssue.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/entity/StockIssueItem.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/entity/StockMovement.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/repository/StockReceiptRepository.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/repository/StockIssueRepository.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/repository/StockMovementRepository.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/service/DocumentCodeGenerator.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/service/InventoryCoreService.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/service/StockReceiptService.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/service/StockIssueService.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/service/StockMovementService.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/dto/*` (`ReceiptCreateRequest`, `ReceiptResponse`, `IssueCreateRequest`, `IssueResponse`, `CancelDocumentRequest`, `StockMovementResponse`)
- Create: `backend/src/main/java/com/smartstock/module/inventory/controller/StockReceiptController.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/controller/StockIssueController.java`
- Create: `backend/src/main/java/com/smartstock/module/inventory/controller/StockMovementController.java`
- Test: `backend/src/test/java/com/smartstock/module/inventory/InventoryIntegrationTest.java`
- Test: `backend/src/test/java/com/smartstock/module/inventory/InventoryConcurrencyIntegrationTest.java`

**Interfaces:**
- Consumes: `Product`, `ProductRepository.findAllByIdInOrderByIdAscForUpdate`, `Supplier`, `SupplierRepository`, `User`, `InsufficientStockException` from Tasks 1–3
- Produces:
  - `InventoryCoreService.applyStockIn(List<StockDelta>, MovementType, ReferenceType, Long refId, String refCode, User actor, String note)`
  - `InventoryCoreService.applyStockOut(List<StockDelta>, MovementType, ReferenceType, Long refId, String refCode, User actor, String note)`
  - `StockReceiptService.createReceipt(ReceiptCreateRequest, ReceiptSource, Long aiScanLogId, UserPrincipal)` (reused by Sprint 2 AI Scan Confirm!)
  - Endpoints: `/api/v1/stock-receipts` (`GET`, `GET /{id}`, `POST`, `POST /{id}/confirm`, `POST /{id}/cancel`), `/api/v1/stock-issues` (`GET`, `GET /{id}`, `POST`, `POST /{id}/cancel`), `/api/v1/stock-movements` (`GET`)

- [ ] **Step 1: Write failing functional & concurrency tests**
  - In `InventoryIntegrationTest`:
    - `receipt_createDraftThenConfirm_increasesStockAndWritesLedger()`: draft does not change stock; confirm adds stock, recomputes `BigDecimal` totals, updates `importPrice` when flag is true, writes `IN_RECEIPT` movement with exact `stockBefore`/`stockAfter`.
    - `receipt_cancelConfirmedByStaff_returns403_andByAdminReversesStock()`: `STAFF` -> `403`; `ADMIN` -> subtracts stock & writes `CANCEL_RECEIPT`; fails `409 INSUFFICIENT_STOCK` if stock already sold.
    - `issue_duplicateProductLinesExceedingStock_returns409()` *(Review Focus #1)*: stock = `5`, issue has 2 lines for same `productId` (qty `4` and qty `3`) -> asserts `409 INSUFFICIENT_STOCK` and stock remains `5` with zero movements written.
    - `issue_cancelConfirmedByAdmin_restoresStockAndWritesCancelIssue()`.
  - In `InventoryConcurrencyIntegrationTest` *(Review Focus #4 / `NFR-INT-01`)*:
    - `concurrentStockIssues_20ThreadsOnStock5_exactly5SucceedAndFinalStockZero()`: uses `ExecutorService(20)` + `CountDownLatch` to issue qty `1` simultaneously -> asserts `successCount == 5`, `conflict409Count == 15`, `finalStock == 0`, ledger count == `5`.
    - `concurrentCrossOrderIssues_noDeadlock()`: 10 threads issue `(A, B)` while 10 threads issue `(B, A)` simultaneously -> asserts zero deadlock exceptions and exact final stock balances.
- [ ] **Step 2: Run tests to verify they fail**
  - Run: `.\gradlew.bat test --tests "com.smartstock.module.inventory.*"` -> Expected: FAIL.
- [ ] **Step 3: Implement `DocumentCodeGenerator` (PostgreSQL `nextval('seq_stock_receipt_code')` / `seq_stock_issue_code`) and `InventoryCoreService` (aggregate duplicate `productId` -> sort ascending -> `FOR UPDATE` -> check all -> mutate & append `StockMovement`)**
- [ ] **Step 4: Implement `StockReceiptService`, `StockIssueService`, `StockMovementService`, DTOs, and Controllers (using `@EntityGraph` to avoid N+1 on list/detail)**
- [ ] **Step 5: Run full backend test suite and verify PASS**
  - Run: `.\gradlew.bat test` -> Expected: PASS (all context, auth, catalog, inventory, and 20-thread concurrency tests green).
- [ ] **Step 6: Commit**
  - `git commit -m "feat(inventory): implement acid receipts, issues, 3-layer negative stock lock, and movements ledger"`

---

### Task 5: Frontend Foundation — React + TS + Vite + Ant Design 5 + Tailwind CSS + Auth & Layout

**Files:**
- Create: `frontend/package.json`, `frontend/tsconfig.json`, `frontend/tsconfig.app.json`, `frontend/vite.config.ts`, `frontend/tailwind.config.js`, `frontend/postcss.config.js`, `frontend/index.html`, `frontend/.env.example`
- Create: `frontend/src/index.css` (Tailwind directives without preflight collision with AntD 5)
- Create: `frontend/src/app/theme.ts` (Ant Design 5 `ConfigProvider` tokens synced with design-system CSS variables)
- Create: `frontend/src/app/queryClient.ts`
- Create: `frontend/src/app/authStore.ts`
- Create: `frontend/src/app/router.tsx`
- Create: `frontend/src/shared/types/api.ts`
- Create: `frontend/src/shared/api/axiosClient.ts` (Bearer attach + single-flight 401 refresh + error extraction)
- Create: `frontend/src/shared/utils/format.ts` (`formatVnd`, `formatDateTime`, `formatDate`)
- Create: `frontend/src/shared/components/MainLayout.tsx` (role-aware sidebar navigation + header user menu)
- Create: `frontend/src/shared/components/ProtectedRoute.tsx`
- Create: `frontend/src/features/auth/authApi.ts`
- Create: `frontend/src/features/auth/LoginPage.tsx` (`SCR-01`)
- Create: `frontend/src/features/auth/UserManagementPage.tsx` (Admin user list, create staff, toggle active status)
- Create: `frontend/src/App.tsx`, `frontend/src/main.tsx`

**Interfaces:**
- Consumes: `/api/v1/auth/*` and `/api/v1/users/*` from Task 2
- Produces:
  - `axiosClient` with typed `ApiResponse<T>` / `PageResponse<T>` helpers
  - `useAuthStore()` exposing `user`, `isAdmin`, `login`, `logout`
  - `formatVnd(amount: number)` -> `"150.000 ₫"`
  - `MainLayout` shell ready for Sprint 1–3 feature routes

- [ ] **Step 1: Consult `.agents/skills/ui-ux-pro-max` and `.agents/skills/design-system` for warehouse retail palette, typography, and AntD 5 tokens**
- [ ] **Step 2: Initialize Vite React-TS project in `frontend/` and install `antd`, `@ant-design/icons`, `tailwindcss`, `postcss`, `autoprefixer`, `@tanstack/react-query`, `axios`, `react-router-dom`, `zustand`, `dayjs`**
  - Configure Tailwind with `corePlugins: { preflight: false }` so Ant Design 5 components render cleanly.
  - Configure Vite dev proxy `/api` -> `http://localhost:8080`.
- [ ] **Step 3: Implement `axiosClient`, `authStore`, `theme.ts`, `format.ts`, `ProtectedRoute`, `MainLayout`**
- [ ] **Step 4: Implement `LoginPage` (`SCR-01`) and `UserManagementPage` (Admin only)**
- [ ] **Step 5: Verify strict TypeScript type-check and production build**
  - Run: `npm run build` in `frontend/` -> Expected: Exit 0 (`tsc -b && vite build` passes cleanly).
- [ ] **Step 6: Commit**
  - `git commit -m "feat(frontend): initialize react ts antd5 tailwind shell, jwt auth client, and user management"`

---

### Task 6: Frontend Catalog & Core Inventory Screens (`SCR-03`, `SCR-04`, `SCR-05`, `SCR-06`, `SCR-09`)

**Files:**
- Create: `frontend/src/features/suppliers/supplierApi.ts`
- Create: `frontend/src/features/suppliers/SupplierFormModal.tsx`
- Create: `frontend/src/features/suppliers/SupplierListPage.tsx` (`SCR-04`)
- Create: `frontend/src/features/products/productApi.ts`
- Create: `frontend/src/features/products/QuickCreateProductModal.tsx` (reusable in Sprint 2 AI Scan!)
- Create: `frontend/src/features/products/ProductFormModal.tsx` (locks `importPrice`/`sellPrice`/`minStockThreshold` when `!isAdmin`)
- Create: `frontend/src/features/products/ProductListPage.tsx` (`SCR-03` with keyword search, `lowStockOnly` toggle, VND right-aligned columns)
- Create: `frontend/src/features/receipts/receiptApi.ts`
- Create: `frontend/src/features/receipts/ReceiptListPage.tsx` (`SCR-05`)
- Create: `frontend/src/features/receipts/ReceiptCreateModal.tsx` (or `ReceiptCreatePage.tsx`)
- Create: `frontend/src/features/receipts/ReceiptDetailDrawer.tsx`
- Create: `frontend/src/features/issues/issueApi.ts`
- Create: `frontend/src/features/issues/IssueListPage.tsx` (`SCR-06`)
- Create: `frontend/src/features/issues/IssueCreatePage.tsx` (shows live `currentStock` per selected SKU + displays per-item `409 INSUFFICIENT_STOCK` alert)
- Create: `frontend/src/features/movements/movementApi.ts`
- Create: `frontend/src/features/movements/StockMovementLedgerPage.tsx` (`SCR-09`)
- Modify: `frontend/src/app/router.tsx` (register all Sprint 1 routes)

**Interfaces:**
- Consumes: `axiosClient`, `useAuthStore`, `formatVnd` from Task 5; Catalog & Inventory REST APIs from Tasks 3–4
- Produces:
  - `QuickCreateProductModal` exported for reuse in Sprint 2 AI Vision Split-View (`SCR-07`)
  - Complete end-to-end Sprint 1 web UI

- [ ] **Step 1: Implement Suppliers feature (`supplierApi`, `SupplierFormModal`, `SupplierListPage`) with role-aware edit/delete buttons**
- [ ] **Step 2: Implement Products feature (`productApi`, `QuickCreateProductModal`, `ProductFormModal`, `ProductListPage`) with `lowStockOnly` filter and locked price/threshold inputs for `STAFF`**
- [ ] **Step 3: Implement Stock Receipts feature (`receiptApi`, `ReceiptListPage`, `ReceiptCreatePage`, `ReceiptDetailDrawer`) supporting `DRAFT` -> `CONFIRMED` and Admin `CANCELLED`**
- [ ] **Step 4: Implement Stock Issues feature (`issueApi`, `IssueListPage`, `IssueCreatePage`) displaying available stock and rich `409 INSUFFICIENT_STOCK` error feedback**
- [ ] **Step 5: Implement Stock Movements Ledger (`movementApi`, `StockMovementLedgerPage`) with product/type/date filters and sign-colored quantity deltas**
- [ ] **Step 6: Verify full Frontend TypeScript + Vite build & full Backend test suite**
  - Run `frontend/`: `npm run build` -> Expected: Exit 0.
  - Run `backend/`: `.\gradlew.bat test` -> Expected: PASS.
- [ ] **Step 7: Commit**
  - `git commit -m "feat(frontend): implement sprint 1 screens for products, suppliers, receipts, issues, and stock ledger"`

---

## Self-Review Checklist (Completed)
- **Spec coverage:** Covers 100% of Sprint 1 requirements (`F01–F04`, `T02–T10`, `FR-AUTH-01..04`, `FR-PROD-01..04`, `FR-SUPP-01`, `FR-RECV-01..04`, `FR-ISSU-01..03`, `FR-MOVE-01`, `NFR-INT-01`, `NFR-SEC-01`).
- **Consistency:** `ProductRepository.findAllByIdInOrderByIdAscForUpdate` produced in Task 3 is consumed by Task 4; `QuickCreateProductModal` produced in Task 6 is designed for Sprint 2 AI Scan reuse; `StockReceiptService.createReceipt` accepts `ReceiptSource` + `aiScanLogId` for Sprint 2 AI Scan confirm reuse.
- **Review Focus:** All 5 high-risk failure modes (duplicate lines, refresh token misuse, deactivated user token, 20-thread concurrency/deadlock, invalid pagination/sort) are pinned with explicit tests in Tasks 2, 3, and 4.
