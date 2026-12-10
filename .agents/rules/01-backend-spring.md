---
trigger: glob
globs: backend/**
description: Comprehensive coding standards, Spring Boot 3 / Java 21 architecture, JPA locking, transaction boundaries, JWT security, file upload safety, and Cloud readiness rules for the backend
---

# Backend Rules (Java 21 + Spring Boot 3.x + Gradle Kotlin DSL)

## 1. Architecture & Code Discipline
- Follow the Modular Monolith layout in `docs/03-ARCHITECTURE.md`:
  - `com.smartstock.common.{api,exception,security,config,util}`
  - `com.smartstock.module.{auth,catalog,inventory,ai}.{controller,service,entity,repository,dto}`
- **Layer boundaries:** Controllers call Services only (never inject Repositories into Controllers). Never accept or return JPA `@Entity` classes in REST endpoints — map via Java `record` DTOs.
- **Java 21 & Spring Boot 3 idioms:**
  - Use **constructor injection only** (`private final` fields); NEVER use `@Autowired` field injection.
  - Use `jakarta.*` packages strictly (never legacy `javax.*`).
  - Use `OffsetDateTime` / `Instant` for `TIMESTAMPTZ` columns and `LocalDate` for document dates (`receiptDate`, `issueDate`); NEVER use `java.util.Date`.
  - Use SLF4J (`LoggerFactory` / `@Slf4j`); NEVER use `System.out.println`.

## 2. REST API Contract, Validation & Pagination
- Every endpoint under `/api/v1/**` MUST return `ApiResponse<T>` (wrapping `PageResponse<T>` for lists) with `success`, `code`, `message`, `data`, `timestamp`, and `traceId` per `docs/03-ARCHITECTURE.md` and `docs/04-API-SPEC.md`.
- Annotate all request DTOs with Jakarta Bean Validation (`@Valid`, `@NotBlank`, `@NotEmpty`, `@Positive`, `@DecimalMin("0.00")`). Normalize `sku` and `code` via `trim().toUpperCase()`.
- **Pagination safety:** Default `page=0, size=20`, cap `size <= 100`, and whitelist allowed `sort` fields so invalid properties cannot cause HTTP `500`.
- **Centralized errors:** Handle all exceptions in `GlobalExceptionHandler` using standard business error codes (`VALIDATION_ERROR`, `INVALID_FILE_FORMAT`, `UNAUTHORIZED`, `FORBIDDEN`, `RESOURCE_NOT_FOUND`, `DUPLICATE_RESOURCE`, `INSUFFICIENT_STOCK`, `INVALID_STATE_TRANSITION`, `AI_INVALID_DOCUMENT`, `AI_RATE_LIMITED`, `AI_PROVIDER_ERROR`). NEVER leak stack traces or raw SQL errors to clients.

## 3. Database, Flyway & JPA Pitfalls
- Set `spring.jpa.hibernate.ddl-auto=validate` and `spring.jpa.open-in-view=false` (disable OSIV to avoid hidden N+1 queries and holding DB connections open during JSON serialization or external I/O).
- Every schema change MUST be a versioned Flyway migration (`backend/src/main/resources/db/migration/V{n}__*.sql`), starting from `V1__init_schema.sql` matching `docs/02-DATABASE.sql`.
- **JPA Entity safety:** NEVER use Lombok `@Data` on `@Entity` classes (triggers lazy loading in `equals`/`hashCode`/`toString`). Use explicit getters/setters (or `@Getter`/`@Setter`) and `@ManyToOne(fetch = FetchType.LAZY)`.
- **Prevent N+1 queries:** Use `@EntityGraph` or `JOIN FETCH` when loading receipts/issues with their `items`, `product`, and `supplier`.
- **Native queries (`pg_trgm`, `v_product_sales_velocity_30d`):** ALWAYS use bound named parameters (`:keyword`); NEVER concatenate user input into SQL strings.
- **Money math:** Map all currency fields to `BigDecimal` with `@Column(precision = 15, scale = 2)` and compute with `RoundingMode.HALF_UP`. Backend ALWAYS recomputes `lineTotal` and `totalAmount`.

## 4. Transactions, Concurrency & Inventory Ledger
- **NEVER hold a `@Transactional` DB transaction open during external I/O** (Gemini/OpenRouter API calls or Cloud file uploads) — doing so exhausts HikariCP connections. Persist `PROCESSING` log -> release DB connection -> call AI -> open short transaction to persist `EXTRACTED` / `FAILED`.
- Use `@Transactional(readOnly = true)` for all read/query service methods and `@Transactional(rollbackFor = Exception.class)` for write methods.
- **InventoryCoreService (Zero Negative Stock & Deadlock Prevention):**
  1. Aggregate duplicate `productId` lines within the same receipt/issue first.
  2. Sort unique `productId` values ascending (`ORDER BY id ASC`) and acquire `LockModeType.PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`).
  3. Validate `currentStock >= requestedQty` for ALL products before modifying any row; collect every shortfall and throw `InsufficientStockException` (`409 INSUFFICIENT_STOCK`) so the entire transaction rolls back cleanly.
  4. Insert immutable `StockMovement` rows (`stockAfter = stockBefore + quantityChange`) — NEVER `UPDATE` or `DELETE` `stock_movements`.
- **Document code generation (`PN-YYYYMMDD-XXXX`, `PX-YYYYMMDD-XXXX`):** Use a PostgreSQL sequence (or unique-constraint safe generator), NEVER race-prone `COUNT(*) + 1`.
- Use `@Version` (Optimistic Locking) on `Product` for concurrent metadata edits, and soft-delete (`is_active = false`) for `Product` and `Supplier`.

## 5. Spring Security 6, JWT & RBAC
- Configure stateless security (`SessionCreationPolicy.STATELESS`), disable CSRF for REST API, and configure CORS strictly from `CORS_ALLOWED_ORIGINS`.
- Distinguish `accessToken` (`tokenType="ACCESS"`, 60m) from `refreshToken` (`tokenType="REFRESH"`, 7d) claims so a refresh token is rejected on protected API endpoints.
- Provide custom `AuthenticationEntryPoint` (`401 UNAUTHORIZED`) and `AccessDeniedHandler` (`403 FORBIDDEN`) that serialize standard JSON `ApiResponse` payloads.
- Verify `user.isActive == true` on both login and token validation so deactivating a `STAFF` account revokes access immediately.
- Enforce RBAC via `@PreAuthorize("hasRole('ADMIN')")` plus explicit service-layer checks (`STAFF` cannot modify product `importPrice`/`sellPrice`/`minStockThreshold`, soft-delete catalog entries, cancel `CONFIRMED` receipts/issues, perform manual adjustments, manage users, or view Dashboard inventory cost value).
- Hash passwords with `BCryptPasswordEncoder` (strength >= 10). NEVER log passwords, JWTs, or AI API keys.

## 6. File Upload Safety & Cloud Readiness
- Validate uploaded invoice images strictly: size `<= 10MB`, verify actual file magic bytes (`JPEG`, `PNG`, `WEBP`), store under sanitized UUID filenames (never trust client filename in paths).
- Serve `/api/v1/ai/receipts/{scanLogId}/image` behind JWT auth with explicit `Content-Type` and `X-Content-Type-Options: nosniff`.
- Abstract file persistence behind `FileStorageService` (`LocalFileStorageService` for local Docker Compose; `CloudinaryFileStorageService` / S3-compatible storage for ephemeral Cloud containers).
- Expose `/actuator/health` publicly for Docker/Render/Railway healthchecks (keep other actuator endpoints disabled/private), attach per-request `traceId` via MDC filter, and tune JVM memory for 512MB Cloud tiers (`-Xmx384m`).
