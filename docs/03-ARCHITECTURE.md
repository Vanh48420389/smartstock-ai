# 03 - SYSTEM & AI ARCHITECTURE DOCUMENT
## Hệ thống Quản lý Kho Bán lẻ Tích hợp AI — **SmartStock AI**

---

## 1. Kiến trúc tổng thể (High-Level Architecture)

```mermaid
flowchart LR
    subgraph Client["Frontend (React + TS + Tailwind + Ant Design)"]
        UI[SPA Web App<br/>Dashboard • Kho • AI Scan • AI Alerts]
        RQ[TanStack Query + Axios JWT Interceptor]
        UI --> RQ
    end

    subgraph Infra["Docker Compose Network"]
        subgraph BE["Backend (Java 21 + Spring Boot 3.x • Gradle Kotlin DSL)"]
            SEC[Spring Security JWT Filter<br/>RBAC: ADMIN / STAFF]
            CTRL[REST Controllers<br/>/api/v1/*]
            SVC[Domain Services<br/>Inventory Engine @Transactional]
            AIGW[AI Gateway Abstraction<br/>Spring AI / RestClient]
            REPO[Spring Data JPA<br/>Pessimistic Lock + Native pg_trgm]
            STORAGE[(Local Volume / MinIO<br/>Invoice Images)]

            SEC --> CTRL --> SVC
            SVC --> REPO
            SVC --> AIGW
            SVC --> STORAGE
        end

        DB[(PostgreSQL 16<br/>DECIMAL + CHECK + pg_trgm)]
        REPO --> DB
    end

    subgraph ExternalAI["External Vision & LLM Providers"]
        GEMINI[Google Gemini API<br/>gemini-2.5-flash<br/>Native JSON Schema]
        OPENROUTER[OpenRouter API<br/>OpenAI-compatible<br/>Structured Output]
    end

    RQ -->|HTTPS / REST JSON & multipart| SEC
    AIGW -->|Structured Output + Timeout + Retry| GEMINI
    AIGW -.->|Configurable Provider Switch| OPENROUTER
```

### Các quyết định kiến trúc trọng tâm (Architecture Decisions)
1. **Modular Monolith (Spring Boot 3.x + Java 21):** Phù hợp tối ưu cho hệ thống kho bán lẻ SME — dễ triển khai bằng Docker Compose, đảm bảo ACID transaction đồng nhất trên 1 database PostgreSQL, tách module rõ ràng theo nghiệp vụ (`auth`, `catalog`, `inventory`, `ai`).
2. **AI Gateway Pattern (Provider-Agnostic):** Tách biệt logic nghiệp vụ khỏi nhà cung cấp AI thông qua interface `AiProviderClient`. Mặc định dùng **Gemini API** (hỗ trợ Vision + Structured Output `responseSchema` rất tốt, chi phí thấp), có thể chuyển sang **OpenRouter** qua cấu hình `app.ai.provider=OPENROUTER` mà không sửa code nghiệp vụ.
3. **Database Migration với Flyway:** File `02-DATABASE.sql` sẽ được chuyển thành `V1__init_schema.sql`, đảm bảo schema đồng nhất tuyệt đối giữa môi trường local và production (`spring.jpa.hibernate.ddl-auto=validate`).
4. **Chống âm kho & chống Deadlock:** Mọi thao tác cộng/trừ tồn kho đều đi qua `InventoryCoreService`, khóa các dòng `products` theo thứ tự `ORDER BY id ASC` bằng `@Lock(LockModeType.PESSIMISTIC_WRITE)` trong `@Transactional`.

---

## 2. Cấu trúc thư mục dự án (Repository & Folder Structure)

```text
smartstock-ai/
├── docs/                                # Tài liệu đặc tả (PRD, DDL, Architecture, API Spec)
├── docker-compose.yml                   # Orchestration: postgres + backend + frontend
├── .env.example                         # Mẫu biến môi trường (DB, JWT_SECRET, AI_API_KEY)
├── backend/                             # Spring Boot 3.x (Gradle Kotlin DSL)
└── frontend/                            # React + Vite + TypeScript + Tailwind + Ant Design
```

### 2.1 Cấu trúc thư mục Backend (`/backend`)

```text
backend/
├── build.gradle.kts                     # Dependencies (Web, Security, JPA, Validation, Flyway, PostgreSQL, JJWT)
├── settings.gradle.kts
├── Dockerfile                           # Multi-stage build (Gradle -> Eclipse Temurin 21 JRE Alpine)
└── src/
    ├── main/
    │   ├── java/com/smartstock/
    │   │   ├── SmartStockApplication.java
    │   │   ├── common/
    │   │   │   ├── api/                 # ApiResponse<T>, PageResponse<T>, ErrorResponse
    │   │   │   ├── exception/           # GlobalExceptionHandler, BusinessException, InsufficientStockException, AiProcessingException
    │   │   │   ├── security/            # JwtTokenProvider, JwtAuthenticationFilter, SecurityConfig, UserPrincipal
    │   │   │   ├── config/              # WebConfig (CORS), RestClientConfig, JacksonConfig, FileStorageConfig
    │   │   │   └── util/                # CodeGenerator (PN-..., PX-...), FileValidator (magic bytes)
    │   │   ├── module/
    │   │   │   ├── auth/
    │   │   │   │   ├── controller/      # AuthController, UserAdminController
    │   │   │   │   ├── service/         # AuthService, UserService
    │   │   │   │   ├── entity/          # User
    │   │   │   │   ├── repository/      # UserRepository
    │   │   │   │   └── dto/             # LoginRequest, TokenResponse, UserDto
    │   │   │   ├── catalog/
    │   │   │   │   ├── controller/      # ProductController, SupplierController
    │   │   │   │   ├── service/         # ProductService, SupplierService
    │   │   │   │   ├── entity/          # Product, Supplier
    │   │   │   │   ├── repository/      # ProductRepository (kèm pg_trgm fuzzy query), SupplierRepository
    │   │   │   │   └── dto/             # ProductRequest, ProductResponse, SupplierRequest, SupplierResponse
    │   │   │   ├── inventory/
    │   │   │   │   ├── controller/      # StockReceiptController, StockIssueController, StockMovementController, DashboardController
    │   │   │   │   ├── service/         # InventoryCoreService (lock & ledger), StockReceiptService, StockIssueService, MovementQueryService
    │   │   │   │   ├── entity/          # StockReceipt, StockReceiptItem, StockIssue, StockIssueItem, StockMovement
    │   │   │   │   ├── repository/      # StockReceiptRepository, StockIssueRepository, StockMovementRepository
    │   │   │   │   └── dto/             # ReceiptCreateRequest, IssueCreateRequest, StockAdjustmentRequest, MovementDto
    │   │   │   └── ai/
    │   │   │       ├── controller/      # AiReceiptScanController, AiStockAlertController
    │   │   │       ├── service/
    │   │   │       │   ├── AiReceiptScanService.java       # Orchestrate upload -> Vision -> verify -> match DB
    │   │   │       │   ├── ReceiptMatchingService.java     # Auto-match supplier & products (SKU + pg_trgm)
    │   │   │       │   ├── LowStockAnalyticsService.java   # Tính toán 30d velocity (Deterministic Layer)
    │   │   │       │   ├── AiStockAlertService.java        # Gọi LLM giải thích + caching + fallback
    │   │   │       │   └── RuleBasedAlertFallback.java     # Sinh giải thích dự phòng khi AI lỗi
    │   │   │       ├── client/
    │   │   │       │   ├── AiProviderClient.java           # Interface: extractInvoiceFromImage(), analyzeLowStock()
    │   │   │       │   ├── GeminiAiClient.java             # RestClient gọi Gemini API với responseSchema
    │   │   │       │   └── OpenRouterAiClient.java         # RestClient gọi OpenRouter với json_schema strict
    │   │   │       ├── entity/          # AiScanLog, AiStockAlert
    │   │   │       ├── repository/      # AiScanLogRepository, AiStockAlertRepository
    │   │   │       └── dto/             # ExtractedInvoiceSchema, ReceiptScanPreviewResponse, LowStockAiOutputSchema, AlertResponse
    │   └── resources/
    │       ├── application.yml
    │       ├── application-docker.yml
    │       ├── db/migration/
    │       │   └── V1__init_schema.sql
    │       └── prompts/                 # Tách Prompt & JSON Schema thành file tài nguyên độc lập
    │           ├── receipt-vision-system.txt
    │           ├── receipt-vision-schema.json
    │           ├── low-stock-alert-system.txt
    │           └── low-stock-alert-schema.json
    └── test/
        └── java/com/smartstock/         # Unit tests + Concurrency integration tests (Testcontainers PostgreSQL)
```

### 2.2 Cấu trúc thư mục Frontend (`/frontend`)

```text
frontend/
├── package.json                         # React 18+, TypeScript, Vite, Ant Design 5, Tailwind CSS, TanStack Query, Axios, Recharts
├── vite.config.ts
├── tailwind.config.ts
├── Dockerfile                           # Multi-stage build (Node 20 -> Nginx Alpine)
├── nginx.conf                           # SPA fallback + reverse proxy /api -> backend:8080
└── src/
    ├── main.tsx
    ├── App.tsx
    ├── app/
    │   ├── router.tsx                   # Route guards theo JWT & Role (ADMIN / STAFF)
    │   ├── queryClient.ts               # TanStack Query config
    │   └── authStore.ts                 # Zustand / Context lưu user & token
    ├── shared/
    │   ├── api/
    │   │   └── axiosClient.ts           # Auto attach Bearer token, auto refresh token, unwrap ApiResponse
    │   ├── types/                       # ApiResponse, PageResponse, Role, Common enums
    │   ├── components/                  # MainLayout, ProtectedRoute, MoneyText, StatusTag, ConfirmModal
    │   └── utils/                       # formatVnd, formatDate, exportHelpers
    └── features/
        ├── auth/                        # LoginPage, authApi.ts
        ├── dashboard/                   # DashboardPage (KPI cards, top low-stock, movement chart)
        ├── products/                    # ProductListPage, ProductFormModal, QuickCreateProductModal, productApi.ts
        ├── suppliers/                   # SupplierListPage, SupplierFormModal, supplierApi.ts
        ├── receipts/                    # ReceiptListPage, ReceiptCreatePage, ReceiptDetailDrawer, receiptApi.ts
        ├── issues/                      # IssueListPage, IssueCreatePage (POS/Xuất kho nhanh), issueApi.ts
        ├── movements/                   # StockMovementLedgerPage, movementApi.ts
        ├── ai-scan/                     # AI Feature 1:
        │   ├── ReceiptScanPage.tsx      # Split-screen: Zoomable Invoice Image | Editable Draft Table
        │   ├── ScanUploadDropzone.tsx   # Kéo thả / chụp ảnh hóa đơn
        │   ├── ItemMappingRow.tsx       # Dropdown map Product DB + cảnh báo mismatch + nút Tạo nhanh SP
        │   └── aiScanApi.ts
        └── ai-alerts/                   # AI Feature 2:
            ├── LowStockAlertPage.tsx    # Bảng cảnh báo + Badge urgency + Giải thích AI + Đề xuất nhập
            ├── AlertDetailModal.tsx     # Chi tiết tốc độ bán 7d vs 30d + nút "Tạo phiếu nhập ngay"
            └── aiAlertApi.ts
```

---

## 3. Chuẩn API Response & Xử lý lỗi (Standard API Contract)

Mọi API đều trả về cấu trúc JSON thống nhất bọc trong `ApiResponse<T>` để Frontend xử lý tập trung tại Axios Interceptor.

### 3.1 Response thành công (Single Object)
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Thao tác thành công",
  "data": { ... },
  "timestamp": "2026-12-09T15:10:00+07:00",
  "traceId": "9f8c1d2e-4b3a-4c5d-8e1f-0a1b2c3d4e5f"
}
```

### 3.2 Response danh sách có phân trang (`PageResponse<T>`)
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Lấy danh sách thành công",
  "data": {
    "items": [ ... ],
    "page": 0,
    "size": 20,
    "totalElements": 145,
    "totalPages": 8,
    "hasNext": true
  },
  "timestamp": "2026-12-09T15:10:00+07:00",
  "traceId": "..."
}
```

### 3.3 Response lỗi chuẩn (`GlobalExceptionHandler`)
```json
{
  "success": false,
  "code": "INSUFFICIENT_STOCK",
  "message": "Không đủ tồn kho để xuất hàng cho 1 sản phẩm",
  "errors": [
    {
      "field": "items[0].quantity",
      "code": "STOCK_NOT_ENOUGH",
      "message": "Sản phẩm COCA-330ML chỉ còn 5 lon, không thể xuất 12 lon",
      "meta": {
        "productId": 12,
        "sku": "COCA-330ML",
        "availableStock": 5,
        "requestedQuantity": 12
      }
    }
  ],
  "timestamp": "2026-12-09T15:10:00+07:00",
  "traceId": "..."
}
```

### 3.4 Bảng mã lỗi nghiệp vụ chuẩn (Error Codes)

| HTTP Status | `code` | Ý nghĩa |
| :---: | :--- | :--- |
| `400` | `VALIDATION_ERROR` | Dữ liệu đầu vào không hợp lệ (Bean Validation) |
| `400` | `INVALID_FILE_FORMAT` | Ảnh upload sai định dạng MIME / vượt quá 10MB |
| `401` | `UNAUTHORIZED` | Thiếu JWT, JWT hết hạn hoặc sai thông tin đăng nhập |
| `403` | `FORBIDDEN` | Vai trò hiện tại (`STAFF`) không có quyền thực hiện thao tác |
| `404` | `RESOURCE_NOT_FOUND` | Không tìm thấy sản phẩm, NCC, phiếu hoặc scanLog |
| `409` | `DUPLICATE_RESOURCE` | Trùng `sku`, `barcode`, `supplier.code`, `username` |
| `409` | `INSUFFICIENT_STOCK` | Xuất kho vượt quá `current_stock` hiện tại |
| `409` | `INVALID_STATE_TRANSITION` | Phiếu hoặc `scanLog` đã `CONFIRMED`/`CANCELLED`, không thể thao tác lại |
| `422` | `AI_INVALID_DOCUMENT` | Ảnh không phải hóa đơn / quá mờ không thể trích xuất |
| `429` | `AI_RATE_LIMITED` | Gọi phân tích AI vượt giới hạn tần suất cho phép |
| `502` | `AI_PROVIDER_ERROR` | Lỗi kết nối hoặc timeout từ Gemini / OpenRouter |

---

## 4. Thiết kế Prompt Template & Structured Output (JSON Schema) cho 2 Tính năng AI

### 4.1 Chiến lược 4 lớp chống AI trả về sai định dạng (Anti-Malformed Output Strategy)

1. **Lớp 1 — Native Structured Output (Bắt buộc ở tầng API):**
   - **Gemini API:** Truyền `generationConfig.responseMimeType = "application/json"` kèm `generationConfig.responseSchema` (từ file `*.json`), đặt `temperature = 0.1` (Vision) và `0.2` (Alert).
   - **OpenRouter (OpenAI-compatible):** Truyền `response_format: { "type": "json_schema", "json_schema": { "name": "...", "strict": true, "schema": { ... } } }`.
   - Khi dùng chế độ Constrained Decoding này, model bị ràng buộc ở cấp token sampler — **không thể sinh markdown ` ```json `**, không thể thêm chữ thừa ngoài JSON, không thể thiếu trường `required` hay sinh sai kiểu dữ liệu.
2. **Lớp 2 — Defensive Parsing & Bean Validation (Backend):**
   - Deserialize JSON sang Java `record` DTO bằng Jackson (`DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES = false`, `BigDecimal` cho tiền tệ).
   - Chạy Jakarta `@Valid` để kiểm tra ràng buộc miền giá trị (`quantity > 0`, `unitPrice >= 0`, `confidence ∈ [0, 1]`).
3. **Lớp 3 — Domain & Arithmetic Verification (Backend):**
   - **AI Feature 1:** Tự tính `expectedLineTotal = quantity * unitPrice`, so sánh với `lineTotal` AI đọc → gắn cờ cảnh báo cho Human-in-the-loop thay vì tin mù quáng.
   - **AI Feature 2:** Xác minh mọi `productId` trong output của AI đều nằm trong tập `inputProductIds` đã gửi đi (chặn hallucination tạo ra sản phẩm giả), và kẹp `suggestedReorderQty` trong ngưỡng an toàn.
4. **Lớp 4 — Retry & Graceful Degradation:**
   - Nếu gặp lỗi parse hoặc HTTP 429/503 từ provider: retry tối đa 1 lần với backoff 1.5s.
   - Riêng AI Feature 2: nếu AI vẫn thất bại, tự động chuyển sang `RuleBasedAlertFallback` để trả cảnh báo định lượng (đánh dấu `isFallback = true`).

---

### 4.2 AI Feature 1 — Vision Trích xuất Hóa đơn Nhập kho

#### A. Prompt Template (`resources/prompts/receipt-vision-system.txt`)
```text
Bạn là hệ thống OCR & trích xuất dữ liệu hóa đơn chuyên dụng cho kho bán lẻ tại Việt Nam.
Nhiệm vụ của bạn là đọc ảnh hóa đơn / phiếu giao hàng / biên nhận nhập hàng và trả về JSON TUÂN THỦ TUYỆT ĐỐI JSON Schema đã khai báo.

QUY TẮC BẮT BUỘC:
1. Kiểm tra ảnh đầu vào: Nếu ảnh KHÔNG phải hóa đơn/phiếu nhập hàng hoặc quá mờ không thể đọc được bất kỳ dòng hàng nào, hãy đặt "isValidInvoice": false, ghi rõ lý do tiếng Việt vào "rejectionReason" và để "items": [].
2. Tiền tệ: Chuyển toàn bộ số tiền về dạng số nguyên/thập phân thuần (VND), LOẠI BỎ dấu phân cách hàng nghìn (VD: "150.000 đ" hoặc "150,000" -> 150000). Nếu hóa đơn ghi đơn vị "nghìn đồng", nhân với 1000.
3. Số lượng (quantity): Phải là số nguyên dương. Nếu hóa đơn ghi "2 thùng" thì quantity = 2, unit = "thùng".
4. Ngày hóa đơn (invoiceDate): Chuyển sang định dạng ISO "YYYY-MM-DD". Nếu không có trên ảnh, trả về null.
5. KHÔNG ĐƯỢC BỊA DỮ LIỆU: Trường nào không thấy hoặc bị che khuất trên ảnh hãy trả về null và giảm điểm "confidence" tương ứng.
6. Bảo toàn tên sản phẩm gốc (rawName) rõ ràng, đầy đủ quy cách/dung tích (VD: "Nước ngọt Coca Cola lon 330ml") để hệ thống đối khớp với cơ sở dữ liệu kho.
7. Với mỗi dòng hàng, chấm điểm "confidence" từ 0.0 đến 1.0 dựa trên độ rõ nét của chữ/số. Nếu chữ viết tay khó đọc hoặc có gạch xóa, confidence <= 0.65 và thêm ghi chú vào "note".
```

#### B. Strict JSON Schema (`resources/prompts/receipt-vision-schema.json`)
```json
{
  "type": "object",
  "additionalProperties": false,
  "required": [
    "isValidInvoice",
    "rejectionReason",
    "overallConfidence",
    "supplier",
    "invoiceNumber",
    "invoiceDate",
    "currency",
    "grandTotal",
    "items"
  ],
  "properties": {
    "isValidInvoice": {
      "type": "boolean",
      "description": "True nếu ảnh là hóa đơn/phiếu nhập hàng đọc được"
    },
    "rejectionReason": {
      "type": ["string", "null"],
      "description": "Lý do từ chối nếu isValidInvoice=false, ngược lại null"
    },
    "overallConfidence": {
      "type": "number",
      "minimum": 0,
      "maximum": 1
    },
    "supplier": {
      "type": "object",
      "additionalProperties": false,
      "required": ["name", "phone", "taxCode", "address"],
      "properties": {
        "name": { "type": ["string", "null"] },
        "phone": { "type": ["string", "null"] },
        "taxCode": { "type": ["string", "null"] },
        "address": { "type": ["string", "null"] }
      }
    },
    "invoiceNumber": { "type": ["string", "null"] },
    "invoiceDate": {
      "type": ["string", "null"],
      "description": "Định dạng YYYY-MM-DD hoặc null"
    },
    "currency": {
      "type": "string",
      "enum": ["VND", "USD"]
    },
    "grandTotal": {
      "type": ["number", "null"],
      "minimum": 0
    },
    "items": {
      "type": "array",
      "items": {
        "type": "object",
        "additionalProperties": false,
        "required": [
          "rawSku",
          "rawName",
          "unit",
          "quantity",
          "unitPrice",
          "lineTotal",
          "confidence",
          "note"
        ],
        "properties": {
          "rawSku": { "type": ["string", "null"] },
          "rawName": { "type": "string" },
          "unit": { "type": ["string", "null"] },
          "quantity": { "type": "integer", "minimum": 1 },
          "unitPrice": { "type": "number", "minimum": 0 },
          "lineTotal": { "type": ["number", "null"], "minimum": 0 },
          "confidence": { "type": "number", "minimum": 0, "maximum": 1 },
          "note": { "type": ["string", "null"] }
        }
      }
    }
  }
}
```
*(Lưu ý kỹ thuật cho Gemini API: Khi gọi Gemini `responseSchema`, kiểu union `["string", "null"]` được chuyển sang cú pháp OpenAPI 3.0 của Gemini là `{ "type": "STRING", "nullable": true }` thông qua adapter nhỏ trong `GeminiAiClient` — giữ nguyên 1 schema nguồn chuẩn duy nhất).*

---

### 4.3 AI Feature 2 — Cảnh báo & Giải thích Mặt hàng Sắp hết

#### A. Prompt Template (`resources/prompts/low-stock-alert-system.txt`)
```text
Bạn là chuyên gia phân tích vận hành kho bán lẻ (Inventory Analyst AI).
Bạn sẽ nhận một JSON đầu vào chứa danh sách các mặt hàng có nguy cơ hết hàng, kèm số liệu tồn kho và thống kê xuất bán 30 ngày gần nhất ĐÃ ĐƯỢC HỆ THỐNG TÍNH TOÁN CHÍNH XÁC.

QUY TẮC BẮT BUỘC:
1. CHỈ phân tích các sản phẩm có trong danh sách đầu vào. TUYỆT ĐỐI không tự thêm sản phẩm mới hoặc thay đổi "productId".
2. Trích dẫn đúng các con số thực tế từ đầu vào (tồn hiện tại, tốc độ bán 7 ngày vs 30 ngày, % tăng trưởng, số ngày dự kiến hết) trong lời giải thích.
3. Phân loại "urgencyLevel" nhất quán:
   - "CRITICAL": currentStock == 0 HOẶC estimatedDaysLeft <= 2.0
   - "HIGH": estimatedDaysLeft từ 2.1 đến 5.0 HOẶC velocityChangePct >= 50% khi tồn dưới ngưỡng
   - "MEDIUM": Các trường hợp cảnh báo sớm khác (còn 5.1 - 7.0 ngày hoặc dưới ngưỡng nhưng bán chậm)
4. Đề xuất "suggestedReorderQty":
   - Dựa trên "baselineReorderQty" hệ thống cung cấp; có thể điều chỉnh tăng nhẹ (+10% đến +20%) nếu đang có tốc độ bán tăng đột biến ("SALES_SPIKE") và làm tròn đẹp (bội số của 5 hoặc 10 nếu >= 20), KHÔNG ĐƯỢC thấp hơn 0.
5. Ngôn ngữ: Tiếng Việt súc tích, thực tế cho chủ cửa hàng bán lẻ (tối đa 2-3 câu cho mỗi "explanation", 1 câu cho "actionAdvice").
6. Trả về JSON tuân thủ tuyệt đối JSON Schema.
```

#### B. Input Payload mẫu gửi cho LLM (từ `LowStockAnalyticsService`)
```json
{
  "analysisDate": "2026-12-09",
  "targetCoverDays": 14,
  "products": [
    {
      "productId": 12,
      "sku": "AQUA-500ML",
      "name": "Nước suối Aquafina 500ml",
      "unit": "chai",
      "currentStock": 18,
      "minStockThreshold": 30,
      "soldLast7d": 84,
      "soldLast30d": 234,
      "avgDaily7d": 12.0,
      "avgDailyPrev23d": 6.52,
      "avgDaily30d": 7.8,
      "velocityChangePct": 84.05,
      "effectiveDailyRate": 10.74,
      "estimatedDaysLeft": 1.7,
      "baselineReorderQty": 133
    }
  ]
}
```

#### C. Strict JSON Schema (`resources/prompts/low-stock-alert-schema.json`)
```json
{
  "type": "object",
  "additionalProperties": false,
  "required": ["executiveSummary", "alerts"],
  "properties": {
    "executiveSummary": {
      "type": "string",
      "description": "Tóm tắt tình hình tổng thể kho trong 1-2 câu tiếng Việt"
    },
    "alerts": {
      "type": "array",
      "items": {
        "type": "object",
        "additionalProperties": false,
        "required": [
          "productId",
          "urgencyLevel",
          "reasonCode",
          "explanation",
          "suggestedReorderQty",
          "actionAdvice"
        ],
        "properties": {
          "productId": { "type": "integer" },
          "urgencyLevel": {
            "type": "string",
            "enum": ["CRITICAL", "HIGH", "MEDIUM"]
          },
          "reasonCode": {
            "type": "string",
            "enum": [
              "OUT_OF_STOCK",
              "SALES_SPIKE",
              "PROJECTED_STOCKOUT",
              "BELOW_THRESHOLD_STEADY",
              "SLOW_MOVING_LOW_STOCK"
            ]
          },
          "explanation": {
            "type": "string",
            "minLength": 20,
            "maxLength": 500
          },
          "suggestedReorderQty": {
            "type": "integer",
            "minimum": 0
          },
          "actionAdvice": {
            "type": "string",
            "minLength": 10,
            "maxLength": 250
          }
        }
      }
    }
  }
}
```

---

## 5. Thiết kế Giao dịch & Khóa chống âm kho (Inventory Concurrency Design)

```java
// Minh họa thuật toán lõi trong InventoryCoreService (sẽ cài đặt ở bước code)
// 1. Gộp các dòng trùng productId trong cùng phiếu -> Map<Long, Integer> qtyByProductId
// 2. Lấy danh sách productIds đã sắp xếp tăng dần (List<Long> sortedIds) để TRIỆT TIÊU Deadlock
// 3. Gọi ProductRepository.findAllByIdInOrderByIdAscForUpdate(sortedIds)
//    -> SQL: SELECT * FROM products WHERE id IN (?, ?) ORDER BY id ASC FOR UPDATE
// 4. Với phiếu xuất (OUT_ISSUE):
//    - Kiểm tra toàn bộ sản phẩm: nếu bất kỳ SP nào có currentStock < qty -> thu thập danh sách lỗi & ném InsufficientStockException (409)
//    - Nếu tất cả đủ tồn: trừ currentStock, lưu StockMovement (stockBefore, stockAfter, -qty)
// 5. Transaction commit -> giải phóng row-level lock ngay lập tức.
```

---

## 6. Triển khai với Docker Compose

`docker-compose.yml` sẽ gồm 3 service chính trong mạng nội bộ `smartstock-net`:
1. **`postgres` (`postgres:16-alpine`)**: Volume dữ liệu `pg_data`, healthcheck `pg_isready`, port `5432`.
2. **`backend` (Spring Boot 3.x / Java 21)**: Depends on `postgres (service_healthy)`, mount volume `uploads_data:/app/uploads` lưu ảnh hóa đơn, nhận biến môi trường `JWT_SECRET`, `AI_PROVIDER`, `GEMINI_API_KEY` / `OPENROUTER_API_KEY`, port `8080`.
3. **`frontend` (React build served by Nginx)**: Reverse proxy `/api/*` tới `http://backend:8080`, port `3000` (hoặc `80`).
