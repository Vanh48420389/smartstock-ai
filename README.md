# SmartStock AI

> **Hệ thống Quản lý Kho Nhỏ (Bán lẻ) tích hợp AI (Vision + LLM)**

![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.4.3-6DB33F?logo=springboot)
![React](https://img.shields.io/badge/React-18.3-61DAFB?logo=react)
![TypeScript](https://img.shields.io/badge/TypeScript-5.6-3178C6?logo=typescript)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker)
![Gemini](https://img.shields.io/badge/AI-Gemini%202.5%20Flash-4285F4?logo=google)

- **Sinh viên thực hiện:** Đoàn Việt Anh
- **Giảng viên hướng dẫn:** Thầy Ngọ Văn Quý
- **Thời gian thực hiện:** 6 tuần (`14/12/2026` – `24/01/2027`, 3 Sprint × 2 tuần)
- **Repository:** https://github.com/Vanh48420389/smartstock-ai
- **Cloud Demo (Live Production):**
  - **Web App (Vercel):** https://smartstock-ai-kappa-murex.vercel.app
  - **Backend API (Railway):** https://smartstock-backend-production-7758e95d.up.railway.app ([Healthcheck](https://smartstock-backend-production-7758e95d.up.railway.app/actuator/health))

---

## 1. Giới thiệu & Tính năng cốt lõi

**SmartStock AI** là ứng dụng web quản lý kho bán lẻ (SME, quy mô 100 – 10.000 SKU) giải quyết 3 bài toán thực tế: nhập liệu hóa đơn thủ công chậm, sai lệch/âm tồn kho khi nhiều người xuất hàng đồng thời, và cảnh báo hết hàng thiếu ngữ cảnh.

### Các phân hệ chính

1. **Xác thực JWT & Phân quyền RBAC (`ADMIN` / `STAFF`)**
   - Stateless JWT HS256 (Access Token + Refresh Token), băm mật khẩu BCrypt.
   - `ADMIN` quản lý tài khoản nhân viên (`POST /api/v1/users`, khóa/mở tài khoản).
2. **Danh mục Sản phẩm & Nhà cung cấp (`Catalog`)**
   - CRUD đầy đủ, định dạng tiền tệ chính xác (`DECIMAL(15, 2)` / `BigDecimal`, `RoundingMode.HALF_UP`).
   - Tìm kiếm mờ tiếng Việt/SKU/tên nhà cung cấp với PostgreSQL `pg_trgm` và `unaccent`.
   - **Xóa mềm (`is_active = false`)** bảo toàn lịch sử kiểm toán; **tuyệt đối không sửa trực tiếp `current_stock`** qua API sản phẩm.
   - Hỗ trợ **Quick Create Product Modal** tái sử dụng ngay trong màn hình duyệt hóa đơn AI.
3. **Phiếu Nhập / Xuất kho ACID & Phòng thủ 3 lớp chống âm kho**
   - Phiếu nhập (`DRAFT` → `CONFIRMED` / `CANCELLED`) và Phiếu xuất bán hàng (`SALE`, `INTERNAL_USE`, `DAMAGED`, `RETURN_TO_SUPPLIER`).
   - **3-Layer Zero Negative Stock:**
     1. Cộng dồn các dòng trùng `productId` trong cùng chứng từ.
     2. Trong `@Transactional`, khóa bi quan `PESSIMISTIC_WRITE` theo thứ tự `product_id ASC` để chống deadlock.
     3. Ràng buộc tầng CSDL `CHECK (current_stock >= 0)`. Thiếu tồn kho rollback toàn bộ và trả HTTP `409` (`INSUFFICIENT_STOCK`).
   - Backend luôn tự tính lại `lineTotal` và `totalAmount`.
4. **Sổ cái biến động bất biến (`stock_movements`) & Kiểm kê `ADMIN`**
   - Append-only ledger (`stock_after = stock_before + quantity_change`). Không `UPDATE`/`DELETE` dòng sổ cái cũ; hủy chứng từ đã chốt sinh bút toán đảo (`CANCEL_RECEIPT`, `CANCEL_ISSUE`).
   - **Điều chỉnh kiểm kê thủ công (`POST /api/v1/stock-movements/adjust`)** chỉ dành cho `ADMIN`, sinh bút toán `ADJUSTMENT_IN` / `ADJUSTMENT_OUT` kèm lý do bắt buộc.
5. **AI Feature 1 — Quét ảnh hóa đơn nhập kho (Vision + Human-in-the-Loop)**
   - Upload ảnh (`JPEG`, `PNG`, `WEBP`, `<= 10MB`), xác thực kích thước và **magic bytes** thực tế, lưu bằng tên UUID (Local Volume hoặc Cloudinary).
   - Gọi **Google Gemini API (`gemini-2.5-flash`)** với Native Structured Output (`responseSchema`); hỗ trợ chuyển đổi sang **OpenRouter** qua `APP_AI_PROVIDER=OPENROUTER`.
   - Backend tự kiểm tra cộng tiền (gắn cờ `LINE_TOTAL_MISMATCH` nếu lệch > 1%), lọc ảo giác `productId`, auto-match NCC & sản phẩm bằng SKU/`pg_trgm`.
   - **An toàn HITL:** AI chỉ tạo bản nháp trong `ai_scan_logs` (`EXTRACTED`), **không tự động cộng tồn kho**. Giao diện **Split-View** (zoom ảnh song song bảng chỉnh sửa) cho phép người dùng rà soát, map/tạo nhanh SP và xác nhận (`POST /api/v1/ai/receipts/{scanLogId}/confirm`) tối đa 1 lần duy nhất (chống xác nhận trùng HTTP `409`).
6. **AI Feature 2 — Cảnh báo & Giải thích mặt hàng sắp hết (30-Day Velocity + LLM)**
   - Áp dụng nguyên tắc *Compute First, Explain Second*: Backend tính chính xác tốc độ bán 7 ngày vs 30 ngày, `%` tăng đột biến (`SALES_SPIKE`), và số ngày dự kiến hết hàng từ view SQL `v_product_sales_velocity_30d`.
   - LLM chỉ diễn giải nguyên nhân bằng tiếng Việt và gợi ý số lượng nhập theo strict JSON Schema, có cache DB, rate-limit và **`RuleBasedAlertFallback`** tự động khi nhà cung cấp AI lỗi/timeout.
   - Theo dõi xử lý cảnh báo (`OPEN` → `ACKNOWLEDGED` / `ORDERED` / `DISMISSED`).
7. **Dashboard tổng quan phân quyền & Dữ liệu mẫu 30 ngày**
   - Biểu đồ **Recharts** nhập/xuất theo `7` / `14` / `30` ngày, KPI thẻ tổng quan, Top 5 sản phẩm cần nhập gấp kèm nút nhập nhanh (`/receipts/new`).
   - `STAFF` bị **ẩn hoàn toàn giá trị tồn kho (giá vốn)** và giá trị nhập (`totalInventoryCostValue = null`, `dailyMovements[].totalInValue = null`) ở cả Backend lẫn Frontend.
   - `DemoDataSeeder` (chỉ chạy khi DB rỗng và `APP_SEED_DEMO_ENABLED=true`) tự nạp **5 nhà cung cấp, 30 sản phẩm** và **30 ngày** giao dịch có cả nhóm bán tăng đột biến (`SALES_SPIKE`), hết hàng (`OUT_OF_STOCK`) và cảnh báo sớm (`PROJECTED_STOCKOUT`).

---

## 2. Kiến trúc hệ thống & Tech Stack

```mermaid
flowchart LR
    subgraph Client["Frontend SPA (React 18 + TS + AntD 5 + Tailwind)"]
        UI["Dashboard • Kho • AI Scan • AI Alerts"]
        RQ["TanStack Query + Axios JWT Interceptor"]
        UI --> RQ
    end

    subgraph Runtime["Docker Compose / Cloud Runtime"]
        NGINX["Nginx 1.27 Alpine (Local Docker)<br/>hoặc Vercel SPA"]
        subgraph BE["Backend (Java 21 + Spring Boot 3.4.3)"]
            SEC["Spring Security JWT Filter<br/>RBAC: ADMIN / STAFF"]
            CTRL["REST Controllers (/api/v1/*)"]
            SVC["Domain Services (@Transactional)<br/>Pessimistic Lock + Dashboard + AI"]
            AIGW["AiProviderClient Gateway<br/>Gemini / OpenRouter + Fallback"]
            STG["FileStorageService<br/>LOCAL | CLOUDINARY"]
            SEC --> CTRL --> SVC
            SVC --> AIGW
            SVC --> STG
        end
        DB[("PostgreSQL 16<br/>DECIMAL • CHECK • pg_trgm • unaccent")]
        SVC --> DB
    end

    subgraph External["External Services"]
        GEMINI["Google Gemini API<br/>(gemini-2.5-flash)"]
        OR["OpenRouter API<br/>(Fallback Provider)"]
        CLD["Cloudinary<br/>(Persistent Image Storage)"]
    end

    RQ -->|"HTTPS / REST JSON & multipart"| NGINX
    NGINX -->|"/api/* proxy"| SEC
    AIGW --> GEMINI
    AIGW -.-> OR
    STG -.-> CLD
```

### Tech Stack

| Tầng | Công nghệ | Phiên bản / Ghi chú |
| :--- | :--- | :--- |
| **Backend** | Java, Spring Boot, Gradle Kotlin DSL | Java `21`, Spring Boot `3.4.3`, Spring Data JPA, Spring Security (JJWT `0.12.6`), Bean Validation, Actuator |
| **Migration & DB** | PostgreSQL, Flyway | PostgreSQL `16` (`pg_trgm`, `unaccent`), Flyway `V1__init_schema.sql` & `V2__add_ai_alert_batch_metadata.sql`, `ddl-auto=validate` |
| **AI Integration** | Google Gemini API, OpenRouter | `gemini-2.5-flash` (primary, native `responseSchema`), OpenRouter (`google/gemini-2.5-flash` fallback) qua `AiProviderClient` |
| **Frontend** | React, TypeScript, Vite | React `18.3`, TypeScript `5.6`, Vite `6.0`, Ant Design `5.25`, Tailwind CSS `3.4` (preflight off), TanStack Query `5.62`, Zustand `5.0`, Axios `1.7`, Recharts `3.11` |
| **Storage** | Local Volume / Cloudinary | `LOCAL` (`/app/uploads`, mặc định Docker) hoặc `CLOUDINARY` (khuyến nghị trên Cloud) |
| **Container & Deploy** | Docker Compose, Nginx, Render, Vercel | Multi-stage Dockerfile (`-Xmx384m -XX:+UseSerialGC` cho BE, Nginx `1.27-alpine` cho FE), `frontend/vercel.json` |
| **Testing** | JUnit 5, Spring Boot Test, Vitest | Integration Test PostgreSQL thật + multi-thread concurrency (`20` threads), Vitest `3.0` + `jsdom` |

---

## 3. Khởi chạy nhanh (1 lệnh với Docker Compose)

> Yêu cầu: **Docker Desktop** (hoặc Docker Engine + Compose v2) đang chạy.

```bash
# 1. Sao chép file mẫu biến môi trường
cp .env.example .env

# 2. Mở .env và điền GEMINI_API_KEY của bạn (lấy miễn phí tại https://aistudio.google.com/)
#    (Nếu chưa điền key, AI Feature 2 vẫn chạy được nhờ RuleBasedAlertFallback;
#     riêng AI Feature 1 quét hóa đơn cần GEMINI_API_KEY hoặc OPENROUTER_API_KEY.)

# 3. Build và khởi chạy toàn bộ 3 service (postgres, backend, frontend)
docker compose up --build -d
```

Sau khi các container sẵn sàng (backend mất ~30–60 giây ở lần khởi động đầu để chạy Flyway và `DemoDataSeeder`):

- **Giao diện Web:** http://localhost:3000 (Nginx phục vụ SPA và reverse-proxy `/api/` sang `backend:8080`)
- **Backend Healthcheck:** http://localhost:8080/actuator/health
- **Dữ liệu demo 30 ngày:** tự động nạp khi `APP_SEED_DEMO_ENABLED=true` và bảng `products` đang rỗng.

Dừng hệ thống:

```bash
docker compose down          # Giữ nguyên dữ liệu DB & ảnh upload
docker compose down -v       # Xóa cả volume để seed lại từ đầu
```

---

## 4. Hướng dẫn phát triển Local (Dev Mode)

### Bước 1: Chạy PostgreSQL 16 qua Docker

```bash
docker compose up -d --wait postgres
```

### Bước 2: Chạy Backend Spring Boot

Trên **Windows (PowerShell)**:

```powershell
# (Tùy chọn) Đặt biến môi trường trước khi chạy
$env:GEMINI_API_KEY="your-gemini-api-key"
$env:APP_SEED_DEMO_ENABLED="true"

.\backend\gradlew.bat -p backend bootRun
```

Trên **macOS / Linux**:

```bash
GEMINI_API_KEY="your-gemini-api-key" APP_SEED_DEMO_ENABLED=true ./backend/gradlew -p backend bootRun
```

- Backend lắng nghe tại `http://localhost:8080`.
- `CORS_ALLOWED_ORIGINS` mặc định trong `application.yml` đã cho phép `http://localhost:5173`.

### Bước 3: Chạy Frontend Vite Dev Server

```bash
npm --prefix frontend ci
npm --prefix frontend run dev
```

- Frontend mở tại `http://localhost:5173`.
- Lưu ý: Trong chế độ local dev, Vite (`frontend/vite.config.ts`) đã tự động proxy `/api` và `/actuator` sang `http://localhost:8080`, vì vậy bạn có thể để trống `VITE_API_BASE_URL` (khớp với `frontend/.env.example`). Chỉ cần đặt `VITE_API_BASE_URL` khi Frontend và Backend chạy trên hai origin khác nhau (ví dụ: Vercel + Render).

---

## 5. Tài khoản Demo mặc định & Phân quyền RBAC

Được khởi tạo tự động bởi `DefaultUserSeeder` khi `APP_SEED_DEFAULT_USERS_ENABLED=true` (trong `application-prod.yml`, mặc định là `false` để an toàn production):

| Vai trò | Username | Password | Quyền hạn chính |
| :--- | :--- | :--- | :--- |
| **`ADMIN`** (Quản trị viên Kho) | `admin` | `Admin@123` | Toàn quyền: xem **tổng giá trị tồn kho (giá vốn)** trên Dashboard, sửa giá nhập/bán & ngưỡng tồn tối thiểu, xóa mềm SP/NCC, hủy phiếu `CONFIRMED`, điều chỉnh kiểm kê (`ADJUSTMENT_IN/OUT`), xem toàn bộ `ai_scan_logs`, quản lý tài khoản nhân viên |
| **`STAFF`** (Nhân viên Kho) | `staff` | `Staff@123` | Xem tồn kho (ẩn giá trị vốn trên Dashboard), tạo SP/NCC mới, lập & xác nhận phiếu nhập/xuất, quét hóa đơn AI (chỉ xem log của chính mình), xem & cập nhật trạng thái cảnh báo AI. Bị chặn `403` trên mọi thao tác chỉ dành cho `ADMIN` |

> **Bảo mật:** Đổi mật khẩu mặc định hoặc tắt `APP_SEED_DEFAULT_USERS_ENABLED=false` sau khi khởi tạo môi trường production.

---

## 6. Biến môi trường (`.env.example`)

| Biến | Mặc định trong `.env.example` | Bắt buộc | Mô tả |
| :--- | :--- | :---: | :--- |
| `BACKEND_PORT` | `8080` | Không | Cổng expose cho container Backend trên máy host (Docker Compose) |
| `FRONTEND_PORT` | `3000` | Không | Cổng expose cho container Frontend Nginx trên máy host (Docker Compose) |
| `DB_HOST` | `localhost` | Có (Prod) | Host PostgreSQL (`docker-compose.yml` tự ghi đè thành `postgres` cho container BE) |
| `DB_PORT` | `5432` | Có (Prod) | Cổng PostgreSQL |
| `DB_NAME` | `smartstock` | Có (Prod) | Tên database |
| `DB_USER` | `smartstock` | Có (Prod) | Username kết nối PostgreSQL |
| `DB_PASSWORD` | `smartstock_dev_password` | Có (Prod) | Mật khẩu kết nối PostgreSQL |
| `JWT_SECRET` | `replace-with-a-secure-random-secret-key-at-least-32-chars` | **Có (Prod)** | Khóa ký HS256 JWT (tối thiểu 32 ký tự; `application-prod.yml` không có fallback yếu) |
| `APP_SEED_DEFAULT_USERS_ENABLED` | `true` | Không | Tự tạo tài khoản `admin`/`staff` khi DB chưa có (prod mặc định `false`) |
| `APP_SEED_DEMO_ENABLED` | `true` | Không | Tự nạp dữ liệu mẫu 30 ngày nếu bảng `products` rỗng (local `application.yml` & prod mặc định `false`, Docker Compose mặc định `true`) |
| `APP_AI_PROVIDER` | `GEMINI` | Không | Nhà cung cấp AI: `GEMINI` hoặc `OPENROUTER` |
| `GEMINI_API_KEY` | `your-gemini-api-key-here` | Khi dùng Gemini | API Key từ Google AI Studio (chỉ lưu ở Backend, không bao giờ gửi xuống Frontend) |
| `OPENROUTER_API_KEY` | `your-openrouter-api-key-here` | Khi dùng OpenRouter | API Key dự phòng OpenRouter |
| `STORAGE_PROVIDER` | `LOCAL` | Không | Nơi lưu ảnh hóa đơn: `LOCAL` hoặc `CLOUDINARY` (không phân biệt hoa/thường) |
| `STORAGE_LOCAL_DIR` | `./uploads` | Khi `LOCAL` | Thư mục lưu ảnh local (Docker Compose dùng `/app/uploads` gắn volume `uploads_data`) |
| `CLOUDINARY_CLOUD_NAME` | `your-cloudinary-cloud-name` | Khi `CLOUDINARY` | Cloud name trên Cloudinary |
| `CLOUDINARY_API_KEY` | `your-cloudinary-api-key` | Khi `CLOUDINARY` | API key trên Cloudinary |
| `CLOUDINARY_API_SECRET` | `your-cloudinary-api-secret` | Khi `CLOUDINARY` | API secret trên Cloudinary (đã redact trong `toString()` và không ghi log) |
| `CLOUDINARY_FOLDER` | `smartstock/receipts` | Không | Thư mục lưu ảnh trên Cloudinary |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:5173` | **Có (Prod)** | Danh sách origin cách nhau bằng dấu phẩy (hỗ trợ wildcard pattern như `https://*.vercel.app`) |

<details>
<summary>Biến môi trường nâng cao / Build & Cloud (<code>application.yml</code>, <code>Dockerfile</code>)</summary>

| Biến | Mặc định | Ghi chú |
| :--- | :--- | :--- |
| `PORT` | `8080` | Cổng lắng nghe HTTP của Spring Boot (Render tự inject) |
| `SPRING_PROFILES_ACTIVE` | *(mặc định)* | Đặt `prod` trên môi trường Cloud để kích hoạt `application-prod.yml` |
| `VITE_API_BASE_URL` | `""` | Base URL Backend (không kèm `/api/v1`) build vào Frontend SPA; để rỗng khi đi qua Nginx proxy |
| `JWT_ACCESS_EXPIRATION_SECONDS` | `3600` | Thời hạn Access Token (giây) |
| `JWT_REFRESH_EXPIRATION_SECONDS` | `604800` | Thời hạn Refresh Token (giây) |
| `GEMINI_MODEL` | `gemini-2.5-flash` | Tên model Gemini |
| `GEMINI_BASE_URL` | `https://generativelanguage.googleapis.com` | Base URL Gemini API |
| `OPENROUTER_MODEL` | `google/gemini-2.5-flash` | Tên model OpenRouter |
| `OPENROUTER_BASE_URL` | `https://openrouter.ai/api/v1` | Base URL OpenRouter API |
| `AI_VISION_TIMEOUT_SECONDS` | `45` | Timeout gọi AI Vision (giây) |
| `AI_ALERT_TIMEOUT_SECONDS` | `30` | Timeout gọi AI Low-Stock Alert (giây) |
| `AI_RETRY_MAX_ATTEMPTS` | `1` | Số lần retry tối đa khi gọi AI |
| `AI_RETRY_BACKOFF_MS` | `1500` | Độ trễ backoff giữa các lần retry (ms) |

</details>

---

## 7. Danh sách Endpoint chính (`/api/v1/*`)

| Nhóm | Method & Path | Phân quyền |
| :--- | :--- | :--- |
| **Health** | `GET /actuator/health` | Public |
| **Auth** | `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `GET /api/v1/auth/me` | Public (login/refresh) / Authenticated |
| **Users** | `GET/POST /api/v1/users`, `PATCH /api/v1/users/{id}/status` | `ADMIN` |
| **Products** | `GET/POST /api/v1/products`, `GET/PUT /api/v1/products/{id}`, `DELETE /api/v1/products/{id}` | Auth (sửa giá/ngưỡng & xóa mềm: `ADMIN`) |
| **Suppliers** | `GET/POST /api/v1/suppliers`, `PUT /api/v1/suppliers/{id}`, `DELETE /api/v1/suppliers/{id}` | GET/POST: Auth / PUT, DELETE: `ADMIN` |
| **Receipts** | `GET/POST /api/v1/stock-receipts`, `GET /api/v1/stock-receipts/{id}`, `POST /api/v1/stock-receipts/{id}/confirm`, `POST /api/v1/stock-receipts/{id}/cancel` | Auth (hủy `CONFIRMED`: `ADMIN`) |
| **Issues** | `GET/POST /api/v1/stock-issues`, `GET /api/v1/stock-issues/{id}`, `POST /api/v1/stock-issues/{id}/cancel` | Auth (hủy `CONFIRMED`: `ADMIN`) |
| **Movements** | `GET /api/v1/stock-movements`, `POST /api/v1/stock-movements/adjust` | GET: Auth / `adjust`: `ADMIN` |
| **Dashboard** | `GET /api/v1/dashboard/summary?days=14` (`7..30`) | Auth (giá trị vốn: `ADMIN` only) |
| **AI Vision** | `POST /api/v1/ai/receipts/scan`, `GET /api/v1/ai/receipts/logs`, `GET /api/v1/ai/receipts/{scanLogId}`, `GET /api/v1/ai/receipts/{scanLogId}/image`, `POST /api/v1/ai/receipts/{scanLogId}/confirm`, `POST /api/v1/ai/receipts/{scanLogId}/reject` | Auth (`STAFF` chỉ xem log của mình) |
| **AI Alerts** | `GET /api/v1/ai/stock-alerts`, `POST /api/v1/ai/stock-alerts/analyze`, `PATCH /api/v1/ai/stock-alerts/{alertId}/status` | Auth |

Chi tiết Request/Response xem tại [docs/04-API-SPEC.md](docs/04-API-SPEC.md).

---

## 8. Kiểm thử tự động & Xác minh chất lượng

### Kết quả kiểm thử đã xác minh trên nhánh `main` (PR #1, #2, #3 đã merge)

| Hạng mục | Lệnh xác minh | Kết quả |
| :--- | :--- | :--- |
| **Backend Tests** (16 suites: Unit, Integration, RBAC, AI, Cloudinary, Concurrency) | `docker compose up -d --wait postgres` → `.\backend\gradlew.bat -p backend test` | **124/124 PASS** (`0` failures, `0` errors, `0` skipped) |
| **Multi-Thread Zero Negative Stock** (`InventoryConcurrencyIntegrationTest`) | `20` thread đồng thời xuất số lượng `1` trên tồn kho `5` | Đúng **`5`** HTTP `201`, **`15`** HTTP `409 INSUFFICIENT_STOCK`, tồn cuối = `0`, **0 deadlock** |
| **Frontend Unit Tests** (8 test files) | `npm --prefix frontend test` | **41/41 PASS** (Vitest) |
| **Frontend Typecheck & Production Build** | `npm --prefix frontend run build` (`tsc -b && vite build`) | **PASS** |
| **Docker Build & Compose Config** | `docker compose config --quiet` & `docker compose build` | **PASS** (BE + FE multi-stage images) |

---

## 9. Tài liệu dự án (`/docs`)

| Tài liệu | Nội dung |
| :--- | :--- |
| [docs/01-PRD.md](docs/01-PRD.md) | Đặc tả yêu cầu sản phẩm, luồng nghiệp vụ & ma trận phân quyền RBAC |
| [docs/02-DATABASE.sql](docs/02-DATABASE.sql) | Thiết kế DDL PostgreSQL 16 (10 bảng, `DECIMAL`, `CHECK`, `pg_trgm`, view 30 ngày) |
| [docs/03-ARCHITECTURE.md](docs/03-ARCHITECTURE.md) | Kiến trúc hệ thống, cấu trúc thư mục BE/FE, Prompt & JSON Schema AI |
| [docs/04-API-SPEC.md](docs/04-API-SPEC.md) | Hợp đồng REST API kèm Request/Response mẫu |
| [docs/05-SRS.md](docs/05-SRS.md) | Đặc tả yêu cầu phần mềm chuẩn IEEE 830 (FR/NFR, Use Case, RTM) |
| [docs/06-DEPLOYMENT.md](docs/06-DEPLOYMENT.md) | Runbook triển khai Cloud miễn phí/chi phí thấp (PostgreSQL 16 + Cloudinary + Render + Vercel) |
| [docs/Ke-Hoach-Du-An-SmartStock-AI-6-Tuan.xlsx](docs/Ke-Hoach-Du-An-SmartStock-AI-6-Tuan.xlsx) | Kế hoạch & bảng theo dõi tiến độ 6 tuần (3 Sprint × 2 tuần) |

---

## 10. Link Cloud Live & Kịch bản Demo

- **Web App (Vercel Production):** https://smartstock-ai-kappa-murex.vercel.app
- **Backend API & PostgreSQL (Railway Production):** https://smartstock-backend-production-7758e95d.up.railway.app (`GET /actuator/health` → `{"status":"UP"}`)
- **Tài khoản demo trên Cloud:** `admin` / `Admin@123` (Quản trị viên) · `staff` / `Staff@123` (Nhân viên kho) — đã nạp sẵn 30 sản phẩm & 30 ngày lịch sử bán lẻ.

Kịch bản demo nghiệm thu gợi ý:
1. Đăng nhập `admin` → xem **Dashboard** (biểu đồ 30 ngày, KPI giá trị tồn kho giá vốn, Top 5 mặt hàng cần nhập gấp).
2. Đăng nhập `staff` → xác nhận **ẩn KPI giá trị vốn** và bị chặn `403` khi cố sửa giá/hủy phiếu đã chốt/điều chỉnh kiểm kê.
3. Vào **AI Quét hóa đơn (`/ai/scan`)** → upload ảnh hóa đơn thật → xem đối khớp Split-View, highlight lệch tiền, map/tạo nhanh sản phẩm → xác nhận tạo phiếu nhập và kiểm tra `stock_movements`.
4. Vào **AI Cảnh báo tồn kho (`/ai/alerts`)** → kích hoạt phân tích → xem giải thích tiếng Việt (`SALES_SPIKE`, `OUT_OF_STOCK`, `PROJECTED_STOCKOUT`) và nút tạo nhanh phiếu nhập.
5. Vào **Sổ cái (`/movements`)** với tài khoản `admin` → thử **Điều chỉnh kiểm kê** và đối chiếu bút toán `ADJUSTMENT_IN` / `ADJUSTMENT_OUT`.
