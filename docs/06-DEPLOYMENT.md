# 06 - CLOUD DEPLOYMENT RUNBOOK
## Hướng dẫn triển khai **SmartStock AI** lên Cloud (Free / Low-Cost Stack)

Tài liệu này hướng dẫn từng bước triển khai **SmartStock AI** chạy live với HTTPS, lưu trữ ảnh hóa đơn bền vững và cấu hình bảo mật chuẩn production (`application-prod.yml`).

### Kiến trúc triển khai khuyến nghị

```mermaid
flowchart LR
    User["Người dùng (Browser / HTTPS)"] --> FE["Vercel<br/>Frontend React SPA (Vite)<br/>frontend/vercel.json"]
    FE -->|"HTTPS REST + JWT"| BE["Render / Railway<br/>Backend Spring Boot Docker<br/>(-Xmx384m -XX:+UseSerialGC)"]
    BE -->|"JDBC SSL"| DB[("Neon / Supabase / Render<br/>PostgreSQL 16<br/>pg_trgm + unaccent")]
    BE -->|"Signed Upload / Fetch"| CLD["Cloudinary (Free Tier)<br/>Ảnh hóa đơn bền vững"]
    BE -->|"Structured JSON Output"| AI["Google Gemini API<br/>(gemini-2.5-flash)<br/>+ OpenRouter fallback"]
```

---

## Bước 1 — Khởi tạo PostgreSQL 16 (Neon / Supabase / Render)

1. Tạo một database **PostgreSQL 16** mới trên **Neon** (free tier), **Supabase**, hoặc **Render Postgres**.
2. Mở SQL Editor của dịch vụ DB vừa tạo và kích hoạt (hoặc xác nhận) 2 extension cần thiết cho `pg_trgm` auto-matching và Flyway `V1__init_schema.sql`:

   ```sql
   CREATE EXTENSION IF NOT EXISTS pg_trgm;
   CREATE EXTENSION IF NOT EXISTS unaccent;
   ```

   *(Ghi chú: `V1__init_schema.sql` cũng có sẵn `CREATE EXTENSION IF NOT EXISTS ...`. Nếu nền tảng cloud giới hạn quyền tạo extension cho user ứng dụng, hãy bật sẵn trước bằng tài khoản quản trị/SQL Editor.)*

3. Ghi lại các thông số kết nối JDBC (Backend tự ghép `jdbc:postgresql://${DB_HOST}:${DB_PORT}/${DB_NAME}` trong `application.yml`):
   - `DB_HOST` (ví dụ: `ep-xxxx.ap-southeast-1.aws.neon.tech` — **không** kèm `https://` hay cổng)
   - `DB_PORT` (mặc định `5432`)
   - `DB_NAME` (ví dụ: `neondb` hoặc `smartstock`)
   - `DB_USER`
   - `DB_PASSWORD`

> **Lưu ý SSL với Neon / Supabase:** Nếu nhà cung cấp bắt buộc SSL mà kết nối báo lỗi handshake, có thể truyền thêm biến `SPRING_DATASOURCE_URL=jdbc:postgresql://<DB_HOST>:<DB_PORT>/<DB_NAME>?sslmode=require` trên Render để ghi đè `spring.datasource.url` (giữ nguyên `DB_USER` / `DB_PASSWORD`).

---

## Bước 2 — Tạo kho lưu ảnh hóa đơn bền vững (Cloudinary Free Tier)

Container miễn phí trên Render/Railway có filesystem **ephemeral** — mọi ảnh lưu ở `./uploads` sẽ bị mất sau mỗi lần restart/redeploy. Hãy dùng **Cloudinary** (tích hợp sẵn trong `CloudinaryFileStorageService`):

1. Đăng ký/đăng nhập [Cloudinary](https://cloudinary.com/) và vào **Dashboard** (hoặc **Settings → API Keys**).
2. Lấy 3 giá trị:
   - `Cloud Name`
   - `API Key`
   - `API Secret`
3. Chuẩn bị các biến môi trường cho Backend:

   ```env
   STORAGE_PROVIDER=CLOUDINARY
   CLOUDINARY_CLOUD_NAME=<your-cloud-name>
   CLOUDINARY_API_KEY=<your-api-key>
   CLOUDINARY_API_SECRET=<your-api-secret>
   CLOUDINARY_FOLDER=smartstock/receipts
   ```

> **Quan trọng:**
> - Khuyến nghị đặt `STORAGE_PROVIDER=CLOUDINARY` (hệ thống hiện đã chuẩn hóa cắt khoảng trắng và không phân biệt hoa/thường qua `StorageProperties` + `FileStorageConfig`).
> - `CLOUDINARY_FOLDER` mặc định trong repo là `smartstock/receipts` (bạn có thể đổi sang tên khác như `smartstock-invoices` nếu muốn).
> - Không bao giờ commit `CLOUDINARY_API_KEY` hay `CLOUDINARY_API_SECRET` vào Git.

---

## Bước 3 — Deploy Backend Spring Boot Docker (Render / Railway)

### Cấu hình dịch vụ Web Service trên Render

1. Chọn **New → Web Service**, kết nối repo `https://github.com/Vanh48420389/smartstock-ai` (nhánh `main` sau khi merge PR).
2. Điền thông số build:
   - **Language / Runtime:** `Docker`
   - **Root Directory:** `backend`
   - **Dockerfile Path:** `Dockerfile` *(tương ứng `backend/Dockerfile` trong repo — đã cấu hình multi-stage build, user non-root `smartstock`, và `ENV JAVA_OPTS="-Xmx384m -XX:+UseSerialGC"` tối ưu cho RAM 512MB)*
   - **Health Check Path:** `/actuator/health` *(công khai trong `SecurityConfig`, `application-prod.yml` đã đặt `show-details: never`)*
   - **Instance Type:** Free (512MB RAM) hoặc Starter

> Nếu dùng **Railway**, chọn **Root Directory** `backend` và Dockerfile `backend/Dockerfile`; Railway tự nhận biến `PORT` (`application.yml` đã dùng `server.port: ${PORT:8080}`).

### Thiết lập Environment Variables cho Backend

Sinh `JWT_SECRET` ngẫu nhiên mạnh tối thiểu 32 ký tự trước khi dán lên Render:

```bash
# Linux / macOS / Git Bash
openssl rand -base64 48

# Windows PowerShell
[Convert]::ToBase64String((1..48 | ForEach-Object { Get-Random -Maximum 256 }))
```

Danh sách biến cần cấu hình trên Render / Railway:

| Biến | Giá trị mẫu | Ghi chú |
| :--- | :--- | :--- |
| `SPRING_PROFILES_ACTIVE` | `prod` | Bắt buộc để kích hoạt `application-prod.yml` |
| `DB_HOST` | `<postgres-host>` | Từ Bước 1 |
| `DB_PORT` | `5432` | Từ Bước 1 |
| `DB_NAME` | `<postgres-db>` | Từ Bước 1 |
| `DB_USER` | `<postgres-user>` | Từ Bước 1 |
| `DB_PASSWORD` | `<postgres-password>` | Secret |
| `JWT_SECRET` | `<chuỗi-ngẫu-nhiên-48+-ký-tự>` | **Bắt buộc** (`application-prod.yml` không có default) |
| `APP_AI_PROVIDER` | `GEMINI` | Đổi thành `OPENROUTER` nếu cần dự phòng |
| `GEMINI_API_KEY` | `<your-gemini-api-key>` | Secret — lấy từ Google AI Studio |
| `OPENROUTER_API_KEY` | `<optional-openrouter-key>` | Tùy chọn dự phòng |
| `STORAGE_PROVIDER` | `CLOUDINARY` | Không phân biệt hoa/thường (khuyến nghị viết hoa) |
| `CLOUDINARY_CLOUD_NAME` | `<your-cloud-name>` | Từ Bước 2 |
| `CLOUDINARY_API_KEY` | `<your-api-key>` | Secret |
| `CLOUDINARY_API_SECRET` | `<your-api-secret>` | Secret |
| `CLOUDINARY_FOLDER` | `smartstock/receipts` | Mặc định của repo |
| `CORS_ALLOWED_ORIGINS` | `https://<your-vercel-app>.vercel.app` | Cập nhật chính xác URL Vercel ở Bước 4 (hỗ trợ nhiều origin cách nhau dấu phẩy hoặc `https://*.vercel.app`) |
| `APP_SEED_DEFAULT_USERS_ENABLED` | `true` *(chỉ lần đầu demo)* | Mặc định `prod` là `false`. Bật `true` lần khởi động đầu để tạo `admin`/`staff`, sau đó đặt lại `false` |
| `APP_SEED_DEMO_ENABLED` | `true` *(chỉ môi trường demo)* | Mặc định `prod` là `false`. Chỉ nạp khi bảng `products` rỗng (`DemoDataSeeder` idempotent) |

3. Bấm **Create Web Service** và theo dõi logs đến khi Flyway migrate xong `V1`, `V2` và ứng dụng báo `Started SmartStockApplication`.
4. Ghi lại URL công khai của Backend: `https://<your-backend>.onrender.com`.

> **Lưu ý cold start (Render Free Tier):** Dịch vụ ngủ sau 15 phút không truy cập; request đầu tiên có thể mất 30–60 giây để đánh thức container. Trước buổi bảo vệ/demo, hãy mở sẵn `/actuator/health` trước 2 phút.

---

## Bước 4 — Deploy Frontend React SPA (Vercel)

1. Đăng nhập [Vercel](https://vercel.com/) → **Add New → Project** → chọn repo `smartstock-ai`.
2. Cấu hình dự án:
   - **Framework Preset:** `Vite`
   - **Root Directory:** `frontend`
   - **Build Command:** `npm run build` *(chạy `tsc -b && vite build`)*
   - **Output Directory:** `dist`
   - **SPA Routing:** Repo đã có sẵn `frontend/vercel.json`:

     ```json
     {
       "rewrites": [
         { "source": "/(.*)", "destination": "/index.html" }
       ]
     }
     ```

3. Thêm Environment Variable trên Vercel:

   | Biến | Giá trị | Lưu ý |
   | :--- | :--- | :--- |
   | `VITE_API_BASE_URL` | `https://<your-backend>.onrender.com` | **Không** có dấu `/` ở cuối và **không** thêm `/api/v1` (`axiosClient.ts` tự ghép path) |

4. Bấm **Deploy**. Sau khi có domain chính thức (ví dụ `https://smartstock-ai.vercel.app`), quay lại **Render → Environment** cập nhật `CORS_ALLOWED_ORIGINS` khớp chính xác URL đó và redeploy Backend nếu cần.

---

## Bước 5 — Post-Deploy Smoke Test Checklist

Thực hiện tuần tự sau khi cả Backend và Frontend đều lên HTTPS:

- [ ] **Healthcheck Backend:** Mở `https://<your-backend>.onrender.com/actuator/health` → trả HTTP `200`, body `{"status":"UP"}` (không lộ chi tiết DB/disk vì `show-details: never`).
- [ ] **CORS & SPA Refresh:** Mở `https://<your-vercel-app>.vercel.app/login`, nhấn `F5` trực tiếp ở `/dashboard` hoặc `/ai/scan` → không lỗi `404` (nhờ `frontend/vercel.json`).
- [ ] **Đăng nhập `ADMIN` (`admin` / `Admin@123`):**
  - Dashboard hiển thị đủ **6 thẻ KPI** (có **"Tổng giá trị tồn kho (Giá vốn)"**), biểu đồ **Recharts** có dữ liệu 30 ngày, Top 5 SP cần nhập gấp.
  - Mở `/movements` → thấy nút **"Điều chỉnh kiểm kê"**.
- [ ] **Đăng nhập `STAFF` (`staff` / `Staff@123`):**
  - Dashboard chỉ hiển thị **5 thẻ KPI** — **ẩn hoàn toàn** tổng giá trị vốn và `Giá trị nhập` trong tooltip biểu đồ.
  - Gọi API quản trị (`POST /api/v1/stock-movements/adjust` hoặc `DELETE /api/v1/products/{id}`) trả HTTP `403`.
- [ ] **AI Feature 1 (Vision + HITL) trên `/ai/scan`:**
  - Upload ảnh hóa đơn thật (`<= 10MB`, JPG/PNG/WEBP) → trả về bản nháp Split-View với ảnh hiển thị rõ bên trái và bảng dòng hàng bên phải.
  - Chỉnh sửa / map sản phẩm và xác nhận tạo phiếu nhập → tồn kho tăng đúng và ghi dòng `IN_RECEIPT` trong `/movements`.
- [ ] **AI Feature 2 (Low-Stock LLM) trên `/ai/alerts`:**
  - Nhấn chạy phân tích → hiển thị danh sách cảnh báo tiếng Việt (`CRITICAL` / `HIGH` / `MEDIUM`, `SALES_SPIKE`, `OUT_OF_STOCK`, `PROJECTED_STOCKOUT`) và đề xuất số lượng nhập.
  - Đổi trạng thái cảnh báo sang `ACKNOWLEDGED` / `ORDERED` thành công.
- [ ] **Xác minh ảnh Cloudinary bền vững sau restart:**
  - Vào Render → **Manual Deploy / Restart** service Backend.
  - Sau khi Backend khởi động lại, mở lại bản nháp/log quét hóa đơn vừa tạo ở `/ai/scan` → ảnh hóa đơn vẫn tải được bình thường từ Cloudinary (HTTP `200`, không `404`).
- [ ] **Bảo mật cuối cùng (tùy chọn sau demo):** Đặt `APP_SEED_DEFAULT_USERS_ENABLED=false`, `APP_SEED_DEMO_ENABLED=false` và đổi mật khẩu tài khoản mặc định nếu dùng thực tế.

---

## Xử lý sự cố thường gặp

| Triệu chứng | Nguyên nhân thường gặp | Cách khắc phục |
| :--- | :--- | :--- |
| Backend không khởi động (`Could not resolve placeholder 'JWT_SECRET'` / `'CORS_ALLOWED_ORIGINS'`) | Thiếu biến bắt buộc của `application-prod.yml` | Khai báo đầy đủ `JWT_SECRET` (>= 32 ký tự) và `CORS_ALLOWED_ORIGINS` trên Render/Railway |
| Ảnh hóa đơn upload lỗi hoặc mất sau restart | Đặt sai giá trị `STORAGE_PROVIDER` (để `LOCAL` hoặc sai tên provider) hoặc thiếu biến `CLOUDINARY_*` | Đặt `STORAGE_PROVIDER=CLOUDINARY` và kiểm tra đủ 3 biến `CLOUDINARY_*` (Backend sẽ fail-fast lúc khởi động nếu thiếu/sai) |
| Trình duyệt báo lỗi CORS | URL Vercel khác `CORS_ALLOWED_ORIGINS` hoặc còn dấu `/` cuối | Đặt `CORS_ALLOWED_ORIGINS=https://<app>.vercel.app` (không có `/` cuối) |
| Frontend gọi sai URL (`/api/v1/api/v1/...` hoặc `https://.../undefined`) | Đặt `VITE_API_BASE_URL` kèm `/api/v1` hoặc chưa rebuild sau khi đổi env | Đặt `VITE_API_BASE_URL=https://<backend>.onrender.com` rồi **Redeploy** Vercel |
| AI Vision báo lỗi quota / timeout | Chạm rate-limit Gemini Free Tier hoặc thiếu key | Kiểm tra `GEMINI_API_KEY`; dự phòng bằng cách đặt `APP_AI_PROVIDER=OPENROUTER` + `OPENROUTER_API_KEY` |
| Container Backend OOM trên Render Free (512MB) | Quá nhiều heap hoặc thread | `backend/Dockerfile` đã đặt `-Xmx384m -XX:+UseSerialGC`; tránh tăng `JAVA_OPTS` quá `384m` trên gói 512MB |
