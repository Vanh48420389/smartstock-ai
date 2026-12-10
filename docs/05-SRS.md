# 05 - SOFTWARE REQUIREMENTS SPECIFICATION (SRS)
## ĐẶC TẢ YÊU CẦU PHẦN MỀM (Chuẩn IEEE 830 / ISO/IEC/IEEE 29148)

### Hệ thống Quản lý Kho Nhỏ (Bán lẻ) Tích hợp AI (Vision + LLM) — **SmartStock AI**

| Thông tin tài liệu | Chi tiết |
| :--- | :--- |
| **Tên dự án** | SmartStock AI — Ứng dụng Web Quản lý Kho Bán lẻ tích hợp AI (Vision + LLM) |
| **Mã tài liệu** | `SMARTSTOCK-SRS-01` |
| **Phiên bản** | `1.0` |
| **Ngày lập** | `09/12/2026` |
| **Người thực hiện** | Đoàn Việt Anh |
| **Giảng viên / Người hướng dẫn** | Thầy Ngọ Văn Quý |
| **Thời gian thực hiện** | 6 tuần (`14/12/2026` – `24/01/2027`, 3 Sprint × 2 tuần, 20 giờ/tuần) |
| **Trạng thái** | Bản hoàn chỉnh v1.0 — Sẵn sàng rà soát trước khi lập trình |

#### Lịch sử phiên bản
| Phiên bản | Ngày | Người cập nhật | Mô tả thay đổi |
| :---: | :---: | :--- | :--- |
| `1.0` | `09/12/2026` | Đoàn Việt Anh | Khởi tạo đầy đủ SRS theo chuẩn IEEE 830, đồng bộ với PRD, DDL, Architecture, API Spec và Kế hoạch 6 tuần |

---

## CHƯƠNG 1: GIỚI THIỆU (INTRODUCTION)

### 1.1 Mục đích tài liệu
Tài liệu Đặc tả Yêu cầu Phần mềm (SRS) này mô tả chi tiết, đầy đủ và không mơ hồ các yêu cầu chức năng (Functional Requirements), yêu cầu phi chức năng (Non-Functional Requirements), giao diện ngoài, mô hình dữ liệu và tiêu chí nghiệm thu của hệ thống **SmartStock AI**. Tài liệu đóng vai trò:
- Cơ sở kỹ thuật thống nhất để lập trình Backend, Frontend, CSDL và tích hợp AI trong 3 Sprint.
- Căn cứ viết kịch bản kiểm thử (Unit Test, Concurrency Integration Test, End-to-End Test) và nghiệm thu dự án cùng Giảng viên hướng dẫn (**Thầy Ngọ Văn Quý**).

### 1.2 Phạm vi sản phẩm (Product Scope)
**SmartStock AI** là ứng dụng web quản lý kho hướng tới cửa hàng bán lẻ, siêu thị mini và kho nhỏ (quy mô 100 – 10.000 SKU), tập trung giải quyết 3 bài toán cốt lõi: quản trị tồn kho chính xác không âm kho, tự động hóa nhập liệu hóa đơn bằng AI Vision có con người kiểm duyệt, và cảnh báo đứt hàng chủ động có giải thích bằng AI LLM.

- **Trong phạm vi (In-Scope — 6 tuần):**
  1. Xác thực JWT & Phân quyền cơ bản 2 vai trò (`ADMIN`, `STAFF`).
  2. Quản lý Danh mục Sản phẩm (SKU, đơn vị tính, giá nhập/bán `DECIMAL`, ngưỡng cảnh báo tối thiểu) và Nhà cung cấp.
  3. Quản lý Phiếu Nhập kho (tăng tồn kho), Phiếu Xuất kho / Bán hàng (trừ tồn kho có Transaction + khóa chống âm kho), Sổ cái Biến động tồn kho (`stock_movements`) và Điều chỉnh kiểm kê (`ADMIN`).
  4. **AI Feature 1 (Vision + Human-in-the-loop):** Upload ảnh hóa đơn → gọi **Google Gemini API (`gemini-2.5-flash`)** trích xuất JSON chuẩn Schema → auto-match NCC & sản phẩm trong PostgreSQL → trả bản nháp (Draft/Preview) dạng Split-View để người dùng chỉnh sửa/map sản phẩm trước khi xác nhận lưu.
  5. **AI Feature 2 (Analytics + LLM):** Tổng hợp sản phẩm sắp hết + lịch sử xuất bán 30 ngày gần nhất → Backend tính tốc độ bán 7 ngày vs 30 ngày & dự kiến ngày hết hàng → gọi **Gemini LLM** giải thích lý do sắp hết và đề xuất số lượng nhập (có cache & Rule-based Fallback).
  6. Dashboard tổng quan kho, kiểm thử đồng thời chống âm kho, đóng gói Docker Compose và **deploy chạy live trên Cloud** (Render/Railway/VPS + Vercel).
- **Ngoài phạm vi (Out-of-Scope — giai đoạn sau):**
  - Quản lý đa kho / điều chuyển liên chi nhánh.
  - Quản lý lô hàng / hạn sử dụng (Batch/FEFO) và số Serial/IMEI.
  - Tích hợp máy in hóa đơn nhiệt vật lý, cổng thanh toán ngân hàng/VNPay hoặc hóa đơn điện tử cơ quan thuế.

### 1.3 Thuật ngữ & Từ viết tắt (Definitions & Acronyms)

| Thuật ngữ | Giải nghĩa trong hệ thống |
| :--- | :--- |
| **SKU** | *Stock Keeping Unit* — Mã định danh duy nhất của từng mặt hàng trong kho (VD: `AQUA-500ML`). |
| **HITL** | *Human-in-the-Loop* — Cơ chế bắt buộc con người kiểm tra, đối khớp và xác nhận kết quả AI trước khi ghi nhận vào tồn kho thật. |
| **Structured Output** | Chế độ ép AI trả về JSON tuân thủ tuyệt đối JSON Schema (`responseSchema` trên Gemini API / `json_schema` strict trên OpenRouter). |
| **Pessimistic Write Lock** | Cơ chế khóa dòng dữ liệu trong PostgreSQL (`SELECT ... FOR UPDATE`) trong một transaction để chặn hai giao dịch đồng thời làm sai/âm tồn kho. |
| **Append-Only Ledger** | Sổ cái chỉ ghi thêm (`stock_movements`), không sửa/xóa bản ghi cũ để đảm bảo minh bạch kiểm toán. |
| **Sales Velocity** | Tốc độ tiêu thụ trung bình theo ngày (`đơn vị/ngày`), dùng để phát hiện bán tăng đột biến và dự báo ngày hết hàng (Stockout). |
| **RBAC** | *Role-Based Access Control* — Phân quyền truy cập theo vai trò (`ADMIN`, `STAFF`). |

### 1.4 Tài liệu tham chiếu
- [01-PRD.md](file:///d:/Dự%20Án%20Thực%20Tập/docs/01-PRD.md) — Đặc tả luồng nghiệp vụ và phân quyền.
- [02-DATABASE.sql](file:///d:/Dự%20Án%20Thực%20Tập/docs/02-DATABASE.sql) — Thiết kế CSDL PostgreSQL (DDL).
- [03-ARCHITECTURE.md](file:///d:/Dự%20Án%20Thực%20Tập/docs/03-ARCHITECTURE.md) — Kiến trúc hệ thống, cấu trúc thư mục, Prompt & JSON Schema AI.
- [04-API-SPEC.md](file:///d:/Dự%20Án%20Thực%20Tập/docs/04-API-SPEC.md) — Đặc tả REST API và mẫu Request/Response.
- [Ke-Hoach-Du-An-SmartStock-AI-6-Tuan.xlsx](file:///d:/Dự%20Án%20Thực%20Tập/docs/Ke-Hoach-Du-An-SmartStock-AI-6-Tuan.xlsx) — Kế hoạch 6 tuần (3 Sprint).

---

## CHƯƠNG 2: MÔ TẢ TỔNG QUAN (OVERALL DESCRIPTION)

### 2.1 Bối cảnh sản phẩm (Product Perspective)
Hệ thống hoạt động theo mô hình Client–Server (SPA + REST API Modular Monolith), tương tác với CSDL PostgreSQL nội bộ, dịch vụ lưu trữ ảnh hóa đơn và dịch vụ AI bên ngoài qua HTTPS:

```mermaid
flowchart LR
    Admin[Quản trị viên / Chủ kho<br/>ADMIN] -->|HTTPS Browser| WebApp
    Staff[Nhân viên kho<br/>STAFF] -->|HTTPS Browser| WebApp

    subgraph SmartStock["Hệ thống SmartStock AI"]
        WebApp[Frontend SPA<br/>React + TS + Ant Design + Tailwind]
        API[Backend REST API<br/>Spring Boot 3 + JWT + JPA]
        DB[(PostgreSQL 16<br/>DECIMAL + CHECK + pg_trgm)]
        WebApp <-->|REST JSON & multipart| API
        API <-->|JDBC / Flyway| DB
    end

    API <-->|HTTPS Structured Output| Gemini[Google Gemini API<br/>gemini-2.5-flash]
    API -.->|Fallback Provider| OpenRouter[OpenRouter API]
    API <-->|Upload / View Images| Storage[(Persistent Volume /<br/>Cloudinary Storage)]
```

### 2.2 Đặc điểm nhóm người dùng (User Classes)

| Vai trò | Mã hệ thống | Mô tả nhiệm vụ chính | Trình độ kỹ thuật |
| :--- | :---: | :--- | :--- |
| **Quản trị viên / Chủ cửa hàng** | `ADMIN` | Toàn quyền quản trị nhân viên, giá nhập/bán, ngưỡng tồn tối thiểu, xóa mềm danh mục, hủy phiếu đã chốt, điều chỉnh kiểm kê, xem tổng giá trị tồn kho và toàn bộ lịch sử quét AI. | Cơ bản (quen dùng web bán hàng/Excel) |
| **Nhân viên kho / Thu ngân** | `STAFF` | Tra cứu sản phẩm/tồn kho, tạo mới sản phẩm/NCC cơ bản, lập & xác nhận phiếu nhập/xuất, upload ảnh hóa đơn AI để đối khớp nhập kho, theo dõi cảnh báo sắp hết hàng. Không sửa được giá/ngưỡng tồn, không xóa danh mục, không hủy phiếu đã chốt. | Cơ bản (cần thao tác nhanh, ít bước, cảnh báo trực quan) |

### 2.3 Môi trường vận hành (Operating Environment)
- **Trình duyệt phía Client:** Chrome, Edge, Firefox, Safari (2 phiên bản mới nhất), hỗ trợ màn hình Desktop (`>= 1280px` tối ưu cho Split-View AI Scan) và Tablet/Mobile cơ bản.
- **Môi trường phát triển / chạy cục bộ:** Docker & Docker Compose (3 container: `postgres:16-alpine`, `backend` Java 21 JRE Alpine, `frontend` Nginx Alpine).
- **Môi trường Cloud Production:**
  - Frontend: Vercel (HTTPS tự động) hoặc Nginx trên VPS.
  - Backend: Render / Railway (chạy từ `Dockerfile` với giới hạn bộ nhớ JVM `-Xmx384m`) hoặc VPS.
  - Database: PostgreSQL 16 Managed (Render / Railway / Neon / Supabase) có bật extension `pg_trgm` và `unaccent`.
  - Lưu trữ ảnh hóa đơn: Persistent Volume (local/VPS/Railway) hoặc Cloudinary / Supabase Storage (khi chạy trên container ephemeral như Render free tier).

### 2.4 Ràng buộc thiết kế & triển khai (Design & Implementation Constraints)
1. **Tech Stack cố định:** Backend Java 21 + Spring Boot 3.x (Gradle Kotlin DSL) + Spring Data JPA + Spring Security JWT; Frontend React + TypeScript + Ant Design 5 + Tailwind CSS; Database PostgreSQL 16 + Docker Compose.
2. **Độ chính xác tiền tệ:** Mọi cột tiền tệ trong CSDL phải dùng `DECIMAL(15, 2)` và trong Java phải dùng `java.math.BigDecimal`; tuyệt đối không dùng `float`/`double`.
3. **An toàn AI (HITL & Anti-Hallucination):** AI Vision không bao giờ tự ghi trực tiếp vào `products.current_stock`; AI Analytics không tự thực hiện phép tính cộng/trừ tồn kho mà chỉ diễn giải số liệu định lượng do Backend tính sẵn.
4. **Bảo mật khóa API:** Toàn bộ `GEMINI_API_KEY`, `OPENROUTER_API_KEY`, `JWT_SECRET` chỉ được nạp qua biến môi trường ở Backend, không bao giờ gửi xuống Frontend hay commit vào Git.

### 2.5 Giả định & Phụ thuộc (Assumptions & Dependencies)
- Máy chủ triển khai có kết nối Internet ra ngoài để gọi tới `generativelanguage.googleapis.com` (Gemini API).
- Đơn vị tính của mỗi sản phẩm trong kho bán lẻ được quản lý theo **số nguyên dương** (chai, lon, thùng, hộp, gói, cái...).
- Dữ liệu tốc độ bán 30 ngày của AI Feature 2 phụ thuộc vào việc nhân viên ghi nhận đầy đủ phiếu xuất kho (`OUT_ISSUE`) trên hệ thống.

---

## CHƯƠNG 3: YÊU CẦU CHỨC NĂNG (FUNCTIONAL REQUIREMENTS)

### 3.1 Sơ đồ Use Case tổng quan

```mermaid
flowchart TB
    ADMIN((ADMIN<br/>Chủ kho))
    STAFF((STAFF<br/>Nhân viên kho))
    GEMINI([Google Gemini API<br/>Vision & LLM])

    subgraph Auth["1. Xác thực & Nhân sự"]
        UC_LOGIN[Đăng nhập / Làm mới JWT]
        UC_USER[Quản lý tài khoản nhân viên]
    end

    subgraph Catalog["2. Danh mục"]
        UC_PROD_VIEW[Xem / Tìm kiếm / Tạo SP]
        UC_PROD_ADMIN[Sửa giá, ngưỡng tồn & Xóa mềm SP/NCC]
        UC_SUPP[Quản lý Nhà cung cấp]
    end

    subgraph Inv["3. Nhập / Xuất & Tồn kho"]
        UC_RECV[Lập & Xác nhận Phiếu nhập]
        UC_ISSU[Lập Phiếu xuất / Bán hàng<br/>Chống âm kho]
        UC_CANCEL[Hủy phiếu đã chốt & Kiểm kê]
        UC_MOVE[Xem Sổ cái Biến động & Dashboard]
    end

    subgraph AI["4. Tính năng AI"]
        UC_AIV[Quét ảnh hóa đơn -> Bản nháp<br/>Đối khớp & Xác nhận nhập kho]
        UC_AIA[Xem & Kích hoạt AI Cảnh báo<br/>Giải thích mặt hàng sắp hết]
    end

    ADMIN --> UC_LOGIN & UC_USER & UC_PROD_VIEW & UC_PROD_ADMIN & UC_SUPP & UC_RECV & UC_ISSU & UC_CANCEL & UC_MOVE & UC_AIV & UC_AIA
    STAFF --> UC_LOGIN & UC_PROD_VIEW & UC_SUPP & UC_RECV & UC_ISSU & UC_MOVE & UC_AIV & UC_AIA

    UC_AIV -.->|Vision + responseSchema| GEMINI
    UC_AIA -.->|LLM + responseSchema| GEMINI
```

---

### 3.2 Phân hệ 1 — Xác thực & Quản lý Tài khoản (`FR-AUTH`)

| Mã yêu cầu | Tên yêu cầu | Ưu tiên | Đặc tả chi tiết |
| :--- | :--- | :---: | :--- |
| **FR-AUTH-01** | Đăng nhập bằng tài khoản & mật khẩu | Bắt buộc | Người dùng gửi `username` và `password`. Hệ thống xác thực hash `BCrypt`, kiểm tra `is_active = true`, trả về `accessToken` (hết hạn 60 phút), `refreshToken` (7 ngày) và thông tin vai trò (`ADMIN`/`STAFF`). Cập nhật `last_login_at`. |
| **FR-AUTH-02** | Làm mới phiên đăng nhập (Refresh Token) | Bắt buộc | Frontend tự động gọi `/api/v1/auth/refresh` khi nhận HTTP `401` do `accessToken` hết hạn; cấp cặp token mới mà không bắt người dùng đăng nhập lại giữa chừng. |
| **FR-AUTH-03** | Kiểm soát truy cập theo vai trò (RBAC) | Bắt buộc | Mọi endpoint (trừ login/refresh) yêu cầu JWT hợp lệ. Nếu `STAFF` gọi API dành riêng cho `ADMIN` (xóa danh mục, hủy phiếu đã chốt, sửa giá/ngưỡng, kiểm kê, quản lý user) → trả HTTP `403 FORBIDDEN`. |
| **FR-AUTH-04** | Quản lý tài khoản nhân viên (`ADMIN`) | Nên có | `ADMIN` được xem danh sách tài khoản, tạo tài khoản `STAFF` mới (kiểm tra trùng `username`/`email`), và khóa/mở khóa (`is_active`) tài khoản nhân viên. |

---

### 3.3 Phân hệ 2 — Quản lý Danh mục Sản phẩm & Nhà cung cấp (`FR-PROD`, `FR-SUPP`)

| Mã yêu cầu | Tên yêu cầu | Ưu tiên | Đặc tả chi tiết |
| :--- | :--- | :---: | :--- |
| **FR-PROD-01** | Xem danh sách & Tìm kiếm sản phẩm | Bắt buộc | Hỗ trợ phân trang, tìm kiếm mờ theo `sku`, `barcode`, `name` (sử dụng `pg_trgm` / `ILIKE`), lọc theo `category` và bộ lọc nhanh `lowStockOnly=true` (`current_stock <= min_stock_threshold`). |
| **FR-PROD-02** | Tạo mới sản phẩm & Tạo nhanh (Quick Create) | Bắt buộc | Bắt buộc có `sku` (tự động viết hoa, duy nhất), `name`, `unit`, `importPrice >= 0`, `sellPrice >= 0`, `minStockThreshold >= 0`. Tồn kho khởi tạo luôn là `0`. Hỗ trợ mở dạng Modal tạo nhanh ngay trong màn hình duyệt hóa đơn AI. |
| **FR-PROD-03** | Cập nhật sản phẩm theo phân quyền | Bắt buộc | `ADMIN` sửa được toàn bộ thuộc tính (trừ `current_stock` bị khóa cứng — không bao giờ nhận từ request update). `STAFF` chỉ sửa được `name`, `unit`, `category`, `description`; nếu gửi thay đổi `importPrice`, `sellPrice`, `minStockThreshold` → từ chối `403`. Dùng Optimistic Lock (`version`) chống ghi đè. |
| **FR-PROD-04** | Xóa mềm sản phẩm (`ADMIN`) | Bắt buộc | Chuyển `is_active = false` thay vì `DELETE` vật lý để bảo toàn toàn vẹn tham chiếu với chứng từ cũ và lịch sử `stock_movements`. |
| **FR-SUPP-01** | CRUD & Tìm kiếm Nhà cung cấp | Bắt buộc | Quản lý `code` (duy nhất), `name`, `phone`, `email`, `address`, `tax_code` (phục vụ AI đối khớp hóa đơn). `STAFF` được xem & tạo mới; `ADMIN` được cập nhật & xóa mềm (`is_active = false`). |

---

### 3.4 Phân hệ 3 — Quản lý Phiếu Nhập kho (`FR-RECV`)

#### Biểu đồ chuyển trạng thái Phiếu nhập kho
```mermaid
stateDiagram-v2
    [*] --> DRAFT : Tạo nháp thủ công / Lưu nháp từ AI Scan
    [*] --> CONFIRMED : Tạo & Xác nhận ngay (confirmImmediately=true)
    DRAFT --> CONFIRMED : Xác nhận nhập kho (Tăng tồn + Ghi stock_movements)
    DRAFT --> CANCELLED : Hủy bản nháp (ADMIN / Người tạo)
    CONFIRMED --> CANCELLED : ADMIN hủy phiếu (Kiểm tra đủ tồn hoàn trả -> Trừ tồn + Ghi CANCEL_RECEIPT)
    CANCELLED --> [*]
```

| Mã yêu cầu | Tên yêu cầu | Ưu tiên | Đặc tả chi tiết |
| :--- | :--- | :---: | :--- |
| **FR-RECV-01** | Tạo phiếu nhập kho | Bắt buộc | Chọn `supplierId` đang hoạt động, ngày nhập, số hóa đơn (tùy chọn), danh sách `items[]` (`productId`, `quantity > 0`, `unitPrice >= 0`). Backend tự sinh mã `PN-YYYYMMDD-XXXX` và tự tính lại `lineTotal = quantity * unitPrice`, `totalAmount = SUM(lineTotal)`. |
| **FR-RECV-02** | Xác nhận phiếu nhập (`CONFIRMED`) | Bắt buộc | Trong 1 `@Transactional`: khóa các dòng `products` liên quan (`ORDER BY id ASC FOR UPDATE`), cộng `current_stock += quantity`, cập nhật `import_price` mới nếu bật `updateProductImportPrice = true`, ghi `stock_movements` (`IN_RECEIPT`, `stock_before`, `stock_after`). |
| **FR-RECV-03** | Hủy phiếu nhập đã xác nhận (`ADMIN`) | Nên có | Chỉ `ADMIN` được hủy phiếu `CONFIRMED` kèm lý do `cancelReason`. Trong `@Transactional` có khóa `FOR UPDATE`, kiểm tra tất cả mặt hàng trong phiếu có `current_stock >= item.quantity`; nếu không đủ tồn để hoàn trả → báo lỗi `409 INSUFFICIENT_STOCK`; nếu đủ → trừ tồn kho và ghi `CANCEL_RECEIPT`. |
| **FR-RECV-04** | Tra cứu & xem chi tiết phiếu nhập | Bắt buộc | Lọc theo mã phiếu, NCC, trạng thái, nguồn (`MANUAL`/`AI_SCAN`), khoảng ngày; hiển thị chi tiết từng dòng hàng và link ảnh gốc (nếu tạo từ AI Scan). |

---

### 3.5 Phân hệ 4 — Quản lý Phiếu Xuất kho / Bán hàng & Chống âm kho (`FR-ISSU`)

| Mã yêu cầu | Tên yêu cầu | Ưu tiên | Đặc tả chi tiết |
| :--- | :--- | :---: | :--- |
| **FR-ISSU-01** | Lập & xác nhận phiếu xuất kho / bán hàng | Bắt buộc | Chọn loại xuất (`SALE`, `INTERNAL_USE`, `DAMAGED`, `RETURN_TO_SUPPLIER`), thông tin khách hàng (tùy chọn), danh sách `items[]` (`productId`, `quantity > 0`, `unitPrice >= 0`). Backend tự sinh mã `PX-YYYYMMDD-XXXX` và tính `totalAmount`. |
| **FR-ISSU-02** | Cơ chế giao dịch & khóa chống âm kho 3 lớp | Bắt buộc | Trong 1 `@Transactional`: (1) Gom nhóm tổng `quantity` theo `productId` (tránh phiếu có 2 dòng trùng SP); (2) Sắp xếp `productId` tăng dần và gọi `SELECT ... FOR UPDATE` để chống Deadlock và Race Condition; (3) Kiểm tra `current_stock >= requested_qty` cho toàn bộ sản phẩm. Nếu bất kỳ SP nào thiếu → rollback hoàn toàn và trả HTTP `409 INSUFFICIENT_STOCK` kèm danh sách chi tiết (`sku`, `availableStock`, `requestedQuantity`). Nếu đủ → trừ tồn kho và ghi `stock_movements` (`OUT_ISSUE`, `quantity_change < 0`). Ràng buộc DB `CHECK (current_stock >= 0)` bảo vệ ở tầng cuối. |
| **FR-ISSU-03** | Hủy phiếu xuất đã xác nhận (`ADMIN`) | Nên có | Chỉ `ADMIN` được hủy kèm `cancelReason`. Cộng hoàn tồn kho cho từng mặt hàng trong transaction có khóa `FOR UPDATE` và ghi `stock_movements` (`CANCEL_ISSUE`). |

---

### 3.6 Phân hệ 5 — Sổ cái Biến động Tồn kho & Kiểm kê (`FR-MOVE`)

| Mã yêu cầu | Tên yêu cầu | Ưu tiên | Đặc tả chi tiết |
| :--- | :--- | :---: | :--- |
| **FR-MOVE-01** | Tra cứu lịch sử biến động (`stock_movements`) | Bắt buộc | Hiển thị danh sách bất biến theo sản phẩm, loại biến động (`IN_RECEIPT`, `OUT_ISSUE`, `ADJUSTMENT_IN/OUT`, `CANCEL_*`), khoảng ngày; mỗi dòng hiển thị rõ `stockBefore`, `quantityChange`, `stockAfter`, `unitPrice`, `referenceCode`, người thao tác và thời gian. |
| **FR-MOVE-02** | Điều chỉnh kiểm kê thủ công (`ADMIN`) | Nên có | `ADMIN` nhập `productId`, `actualStock >= 0` và `note` lý do chênh lệch. Trong transaction khóa `FOR UPDATE`, tính `diff = actualStock - currentStock`; nếu `diff != 0` thì cập nhật tồn kho và ghi `ADJUSTMENT_IN` hoặc `ADJUSTMENT_OUT`. |

---

### 3.7 Phân hệ 6 — AI Feature 1: Nhập phiếu từ Ảnh chụp Hóa đơn (`FR-AIV`)

#### Bảng yêu cầu chức năng
| Mã yêu cầu | Tên yêu cầu | Ưu tiên | Đặc tả chi tiết |
| :--- | :--- | :---: | :--- |
| **FR-AIV-01** | Upload & kiểm tra an toàn ảnh hóa đơn | Bắt buộc | Endpoint `POST /api/v1/ai/receipts/scan` (`multipart/form-data`). Chỉ chấp nhận `JPEG`, `PNG`, `WEBP`, dung lượng `<= 10MB`, kiểm tra magic bytes thực tế. Lưu ảnh gốc vào Storage (Local Volume / Cloudinary) và tạo bản ghi `ai_scan_logs` trạng thái `PROCESSING`. |
| **FR-AIV-02** | Trích xuất JSON chuẩn Schema bằng Gemini Vision | Bắt buộc | Gửi ảnh + System Prompt tiếng Việt + `responseSchema` nghiêm ngặt tới `gemini-2.5-flash` (`temperature = 0.1`, timeout `45s`, retry 1 lần khi lỗi mạng/5xx). Lưu `raw_ai_response`, `extracted_json`, số token và `latency_ms`. |
| **FR-AIV-03** | Kiểm tra số học & Auto-Matching với CSDL | Bắt buộc | Backend tự tính `computedLineTotal = quantity * unitPrice`, so sánh với `extractedLineTotal` (nếu lệch `> 1%` → gắn cảnh báo `LINE_TOTAL_MISMATCH`); tương tự với `grandTotal`. Tự động đối khớp NCC (`tax_code` → `phone` → `pg_trgm name`) và từng dòng sản phẩm (`sku`/`barcode` → `pg_trgm name` top 3 ứng viên). Cập nhật `ai_scan_logs.status = 'EXTRACTED'`. |
| **FR-AIV-04** | Giao diện kiểm duyệt Split-View (Human-in-the-loop) | Bắt buộc | Hiển thị ảnh hóa đơn gốc (có zoom/xoay) bên trái và bảng bản nháp chỉnh sửa được bên phải. Highlight đỏ/vàng các dòng `UNMATCHED`, `confidence < 0.75`, hoặc `LINE_TOTAL_MISMATCH`. Cho phép chọn NCC/SP từ dropdown, sửa số lượng/đơn giá, xóa/thêm dòng, hoặc bấm **"+ Tạo nhanh sản phẩm"** cho mặt hàng mới. |
| **FR-AIV-05** | Xác nhận lưu phiếu nhập hoặc Hủy bản nháp | Bắt buộc | Khi user bấm xác nhận (`POST /api/v1/ai/receipts/{scanLogId}/confirm`): validate mọi dòng đã map `productId` hợp lệ, gọi lõi tạo & xác nhận phiếu nhập (`source = 'AI_SCAN'`), cộng tồn kho, ghi `stock_movements`, chuyển `ai_scan_logs.status = 'CONFIRMED'` và gán `linked_receipt_id`. Chặn confirm lần 2 (`409 INVALID_STATE_TRANSITION`). Hỗ trợ nút Hủy bản nháp (`REJECTED`). |

#### Đặc tả Use Case chi tiết — `UC-01: Nhập kho từ ảnh chụp hóa đơn (AI Vision)`
- **Actor:** `ADMIN` hoặc `STAFF` (đã đăng nhập).
- **Tiền điều kiện (Preconditions):** Người dùng có ảnh hóa đơn/phiếu giao hàng từ NCC; hệ thống đã cấu hình `GEMINI_API_KEY`.
- **Luồng chính (Main Flow):**
  1. Người dùng mở màn hình **Quét hóa đơn AI** (`SCR-07`) và kéo thả/chọn ảnh hóa đơn.
  2. Frontend gọi `POST /api/v1/ai/receipts/scan` (`multipart/form-data`) và hiển thị trạng thái đang phân tích.
  3. Backend validate file, lưu ảnh, gọi Gemini Vision với `responseSchema`, kiểm tra cộng tiền, chạy auto-match với bảng `suppliers` & `products`, lưu `ai_scan_logs` (`EXTRACTED`) và trả về `ReceiptScanPreviewResponse`.
  4. Frontend hiển thị màn hình đối chiếu song song (Split-View): ảnh gốc bên trái, thông tin NCC + bảng mặt hàng bên phải.
  5. Người dùng kiểm tra từng dòng, chọn đúng sản phẩm từ gợi ý (hoặc chỉnh sửa số lượng/đơn giá bị lệch), rồi bấm **"Xác nhận nhập kho"**.
  6. Frontend gọi `POST /api/v1/ai/receipts/{scanLogId}/confirm`.
  7. Backend chạy transaction tạo `stock_receipts` (`CONFIRMED`, `source = AI_SCAN`), tăng tồn kho, ghi `stock_movements`, đánh dấu `ai_scan_logs` là `CONFIRMED` và trả về phiếu nhập hoàn chỉnh.
- **Luồng thay thế (Alternative Flows):**
  - **A1 (Sản phẩm mới chưa có trong kho):** Tại dòng gắn nhãn `UNMATCHED`, người dùng nhấn **"+ Tạo nhanh SP"**, modal điền sẵn tên/đơn vị/giá nhập từ AI → gọi `POST /api/v1/products` → tự động gán `productId` mới vào dòng đó.
  - **A2 (Lưu nháp chưa cộng tồn):** Người dùng chọn `saveAsDraft = true` để tạo phiếu `DRAFT` và xác nhận sau.
- **Luồng ngoại lệ (Exception Flows):**
  - **E1 (Ảnh không phải hóa đơn / quá mờ):** Gemini trả `isValidInvoice = false` → Backend lưu `ai_scan_logs` trạng thái `FAILED`, trả `422 AI_INVALID_DOCUMENT` kèm lý do tiếng Việt để người dùng chụp lại hoặc chuyển sang nhập tay.
  - **E2 (AI API timeout / lỗi mạng):** Backend retry 1 lần; nếu vẫn lỗi trả `502 AI_PROVIDER_ERROR`, không tạo phiếu nhập và giữ ảnh trong log lỗi.
- **Hậu điều kiện (Postconditions):** Tồn kho tăng chính xác theo dữ liệu con người đã duyệt; mọi số liệu gốc từ AI và phiếu nhập cuối cùng được liên kết truy vết qua `ai_scan_log_id`.

---

### 3.8 Phân hệ 7 — AI Feature 2: Cảnh báo & Giải thích Mặt hàng Sắp hết (`FR-AIA`)

#### Bảng yêu cầu chức năng
| Mã yêu cầu | Tên yêu cầu | Ưu tiên | Đặc tả chi tiết |
| :--- | :--- | :---: | :--- |
| **FR-AIA-01** | Tổng hợp định lượng tốc độ bán 30 ngày (Backend) | Bắt buộc | Truy vấn View `v_product_sales_velocity_30d` tổng hợp `stock_movements` (`OUT_ISSUE`) trong 30 ngày gần nhất: tính `sold_7d`, `sold_30d`, `avg_daily_7d`, `avg_daily_prev_23d`, `velocity_change_pct`, `effective_daily_rate`, `estimated_days_left` và `baseline_reorder_qty` (mặc định phủ hàng `targetCoverDays = 14` ngày). |
| **FR-AIA-02** | Lọc ứng viên cảnh báo chủ động | Bắt buộc | Chọn các sản phẩm đang hoạt động thỏa: `current_stock <= min_stock_threshold` **HOẶC** `estimated_days_left <= 7.0` ngày (cảnh báo sớm trước khi chạm ngưỡng). Sắp xếp theo mức độ khẩn cấp, lấy tối đa `maxItems` (mặc định 20 SP/lần phân tích). |
| **FR-AIA-03** | Gọi Gemini LLM giải thích & đề xuất nhập + Fallback | Bắt buộc | Đóng gói JSON số liệu đã tính gửi Gemini LLM với Strict JSON Schema (`executiveSummary`, `alerts[]`: `productId`, `urgencyLevel`, `reasonCode`, `explanation`, `suggestedReorderQty`, `actionAdvice`). Backend xác minh mọi `productId` trả về thuộc danh sách đầu vào. Lưu vào `ai_stock_alerts` với cache TTL `6 giờ` (và rate-limit refresh `1 lần / 5 phút`). Nếu LLM lỗi/timeout → tự động chạy `RuleBasedAlertFallback` (`isFallback = true`). |
| **FR-AIA-04** | Theo dõi & xử lý cảnh báo trên UI | Bắt buộc | Hiển thị tóm tắt tình hình kho, bảng cảnh báo phân màu `CRITICAL` / `HIGH` / `MEDIUM`, lời giải thích tiếng Việt, so sánh tốc độ bán 7 ngày vs 30 ngày, nút **"Đánh dấu đã đặt hàng"** (`ACKNOWLEDGED`/`ORDERED`/`DISMISSED`) và nút **"Tạo phiếu nhập nhanh"** điền sẵn sản phẩm & số lượng AI đề xuất. |

#### Đặc tả Use Case chi tiết — `UC-02: Phân tích & Giải thích cảnh báo sắp hết hàng (AI LLM)`
- **Actor:** `ADMIN` hoặc `STAFF`.
- **Tiền điều kiện:** Hệ thống có sản phẩm đang kinh doanh và lịch sử `stock_movements`.
- **Luồng chính:**
  1. Người dùng mở trang **Cảnh báo tồn kho AI** (`SCR-08`). Frontend gọi `GET /api/v1/ai/stock-alerts` hiển thị kết quả mới nhất từ cache DB (`< 200ms`).
  2. Người dùng nhấn **"Phân tích mới bằng AI"** (tùy chọn `targetCoverDays`, mặc định `14` ngày) → gọi `POST /api/v1/ai/stock-alerts/analyze`.
  3. Backend tính toàn bộ chỉ số định lượng 30 ngày bằng SQL/Java, lọc danh sách sản phẩm nguy cơ cao.
  4. Nếu có ứng viên, Backend gọi Gemini LLM với `responseSchema` để sinh tóm tắt và lời giải thích chi tiết từng mặt hàng, kiểm tra hợp lệ `productId`, lưu batch mới vào `ai_stock_alerts` và trả về Frontend.
  5. Người dùng đọc giải thích, nhấn **"Tạo phiếu nhập"** (chuyển sang form phiếu nhập điền sẵn SP + `suggestedReorderQty`) hoặc cập nhật trạng thái cảnh báo sang `ORDERED`.
- **Luồng thay thế & Ngoại lệ:**
  - **A1 (Kho ổn định — 0 sản phẩm nguy cơ):** Không gọi LLM (tiết kiệm token), trả danh sách rỗng kèm thông báo *"Tồn kho hiện tại ổn định, chưa có mặt hàng nguy cơ hết hàng"*.
  - **E1 (Gemini API lỗi / hết quota / timeout 30s):** Hệ thống tự chuyển sang `RuleBasedAlertFallback`, sinh lời giải thích định lượng tiếng Việt theo công thức có sẵn, gắn cờ `isFallback = true` và hiển thị thông báo nhẹ trên UI.

---

### 3.9 Phân hệ 8 — Dashboard Tổng quan (`FR-DASH`)

| Mã yêu cầu | Tên yêu cầu | Ưu tiên | Đặc tả chi tiết |
| :--- | :--- | :---: | :--- |
| **FR-DASH-01** | Thẻ chỉ số KPI theo phân quyền | Nên có | Hiển thị tổng số SKU đang bán, số mặt hàng sắp hết (`current_stock <= min_stock_threshold`), số phiếu nhập/xuất trong ngày và 7 ngày gần nhất. Riêng **Tổng giá trị tồn kho (theo giá nhập)** chỉ trả về cho `ADMIN` (`STAFF` nhận `null` và ẩn thẻ). |
| **FR-DASH-02** | Biểu đồ biến động nhập/xuất & Top cảnh báo | Nên có | Biểu đồ cột/đường tổng lượng nhập và xuất trong 7–30 ngày gần nhất cùng danh sách Top 5 sản phẩm cần nhập gấp dẫn trực tiếp sang trang Cảnh báo AI. |

---

## CHƯƠNG 4: YÊU CẦU GIAO DIỆN NGOÀI (EXTERNAL INTERFACE REQUIREMENTS)

### 4.1 Giao diện người dùng (UI — Ant Design 5 + Tailwind CSS)
Hệ thống sử dụng **Ant Design 5** cho các thành phần dữ liệu nghiệp vụ (Table, Form, Modal, Drawer, Upload, Image Preview, Tag, DatePicker, Statistic) kết hợp **Tailwind CSS** cho bố cục, khoảng cách và responsive (tắt hoặc cô lập Tailwind preflight để tránh xung đột style với Ant Design).

| Mã màn hình | Tên màn hình | Quyền truy cập | Thành phần chính |
| :---: | :--- | :---: | :--- |
| `SCR-01` | Đăng nhập | Public | Form AntD đăng nhập, xử lý thông báo lỗi rõ ràng |
| `SCR-02` | Dashboard Tổng quan | `ADMIN`, `STAFF` | KPI Cards (ẩn giá vốn với Staff), biểu đồ nhập/xuất, Top cảnh báo tồn |
| `SCR-03` | Quản lý Sản phẩm | `ADMIN`, `STAFF` | Bảng phân trang, tìm kiếm nhanh, lọc sắp hết, Modal tạo/sửa (khóa trường giá với Staff) |
| `SCR-04` | Quản lý Nhà cung cấp | `ADMIN`, `STAFF` | Bảng NCC, tìm kiếm theo tên/SĐT/MST, Modal tạo/sửa |
| `SCR-05` | Phiếu Nhập kho | `ADMIN`, `STAFF` | Danh sách phiếu (badge nguồn `MANUAL`/`AI_SCAN`), form lập phiếu, Drawer chi tiết |
| `SCR-06` | Phiếu Xuất kho / Bán hàng | `ADMIN`, `STAFF` | Form chọn nhanh SP có hiển thị tồn khả dụng, chặn nhập vượt tồn ngay ở UI & xử lý lỗi `409` từ BE |
| `SCR-07` | **Quét hóa đơn AI (Split-View)** | `ADMIN`, `STAFF` | Dropzone upload ảnh; Split-View trái (AntD Image zoom/xoay) — phải (bảng Draft chỉnh sửa, dropdown map SP, nút "+ Tạo nhanh SP", highlight cảnh báo) |
| `SCR-08` | **Cảnh báo tồn kho AI** | `ADMIN`, `STAFF` | Banner tóm tắt AI, bảng cảnh báo theo `CRITICAL`/`HIGH`/`MEDIUM`, biểu đồ tốc độ bán 7d vs 30d, nút tạo phiếu nhập nhanh |
| `SCR-09` | Sổ cái Biến động & Kiểm kê | `ADMIN`, `STAFF` | Lịch sử `stock_movements` có bộ lọc đa tiêu chí; nút "Điều chỉnh kiểm kê" dành riêng cho `ADMIN` |
| `SCR-10` | Quản trị Nhân viên & AI Logs | `ADMIN` | Danh sách tài khoản nhân viên (`STAFF`), lịch sử `ai_scan_logs` (trạng thái, độ tin cậy, token, latency) |

### 4.2 Giao diện phần mềm & API
- Toàn bộ giao tiếp FE ↔ BE đi qua REST API prefix `/api/v1/*`, bọc chuẩn `ApiResponse<T>` / `PageResponse<T>` như đặc tả tại [04-API-SPEC.md](file:///d:/Dự%20Án%20Thực%20Tập/docs/04-API-SPEC.md).
- Định dạng thời gian trao đổi JSON theo ISO-8601 có múi giờ (`YYYY-MM-DDTHH:mm:ss+07:00`).

### 4.3 Giao diện tích hợp dịch vụ ngoài
- **Google Gemini API (`gemini-2.5-flash`):** Giao tiếp qua HTTPS REST (`RestClient`), truyền `generationConfig.responseMimeType = "application/json"` và `responseSchema`. Cấu hình fallback sang **OpenRouter API** qua biến môi trường `APP_AI_PROVIDER`.
- **Cloud Storage cho ảnh hóa đơn:** Abstract qua interface `FileStorageService` với 2 implementation: `LocalFileStorageService` (Docker Compose local) và `CloudinaryStorageService` / `S3CompatibleStorageService` (Cloud deploy để không mất ảnh khi container restart).

---

## CHƯƠNG 5: YÊU CẦU DỮ LIỆU & QUY TẮC NGHIỆP VỤ

### 5.1 Mô hình thực thể quan hệ (ERD — 10 bảng PostgreSQL)

```mermaid
erDiagram
    users ||--o{ stock_receipts : "created/confirmed"
    users ||--o{ stock_issues : "created/confirmed"
    users ||--o{ stock_movements : "created_by"
    users ||--o{ ai_scan_logs : "created_by"
    users ||--o{ ai_stock_alerts : "created/handled"

    suppliers ||--o{ stock_receipts : "supplies"
    ai_scan_logs |o--o| stock_receipts : "linked_receipt"

    stock_receipts ||--|{ stock_receipt_items : "contains"
    products ||--o{ stock_receipt_items : "in_receipt"

    stock_issues ||--|{ stock_issue_items : "contains"
    products ||--o{ stock_issue_items : "in_issue"

    products ||--o{ stock_movements : "ledger"
    products ||--o{ ai_stock_alerts : "alerted_for"
```
*(Chi tiết kiểu dữ liệu, khóa ngoại, index `pg_trgm`, trigger và view `v_product_sales_velocity_30d` tuân thủ 100% file [02-DATABASE.sql](file:///d:/Dự%20Án%20Thực%20Tập/docs/02-DATABASE.sql)).*

### 5.2 Danh mục Quy tắc nghiệp vụ cốt lõi (Business Rules)

| Mã quy tắc | Quy tắc nghiệp vụ |
| :---: | :--- |
| **BR-01** | Tồn kho (`products.current_stock`) **không bao giờ nhỏ hơn 0** trong mọi tình huống (kể cả truy cập đồng thời). |
| **BR-02** | Không cho phép sửa trực tiếp `current_stock` qua API sản phẩm; mọi thay đổi tồn kho bắt buộc phát sinh chứng từ hoặc phiếu kiểm kê và ghi 1 bản ghi tương ứng vào `stock_movements`. |
| **BR-03** | Bảng `stock_movements` là sổ cái bất biến (append-only): cấm `UPDATE`/`DELETE`; hủy phiếu phải sinh bút toán đảo (`CANCEL_RECEIPT` / `CANCEL_ISSUE`) và thỏa `stock_after = stock_before + quantity_change`. |
| **BR-04** | Toàn bộ tính toán thành tiền (`line_total`, `total_amount`) phải được Backend tính lại bằng `BigDecimal` với `RoundingMode.HALF_UP`, không tin số tổng do Frontend gửi. |
| **BR-05** | AI Vision **không bao giờ** tự động xác nhận phiếu nhập hoặc thay đổi tồn kho; bắt buộc có bước con người xác nhận (`POST .../confirm`). |
| **BR-06** | Một bản ghi `ai_scan_logs` chỉ được xác nhận tối đa 1 lần (ràng buộc logic + `UNIQUE INDEX` trên `linked_receipt_id`). |
| **BR-07** | Sản phẩm và Nhà cung cấp đã có chứng từ liên quan chỉ được xóa mềm (`is_active = false`). |
| **BR-08** | Nhân viên (`STAFF`) không xem được tổng giá trị tồn kho (giá vốn) trên Dashboard, không sửa được giá nhập/bán/ngưỡng tồn tối thiểu và không hủy được phiếu đã `CONFIRMED`. |

---

## CHƯƠNG 6: YÊU CẦU PHI CHỨC NĂNG (NON-FUNCTIONAL REQUIREMENTS)

| Mã NFR | Nhóm | Yêu cầu đo lường được |
| :---: | :--- | :--- |
| **NFR-PERF-01** | Hiệu năng | 95% (p95) các API CRUD danh mục, lập phiếu nhập/xuất và tra cứu sổ cái phản hồi trong `<= 300ms` với 10.000 SKU và 100.000 dòng `stock_movements`. |
| **NFR-PERF-02** | Hiệu năng | API quét hóa đơn AI Vision hoàn tất trong `<= 15 giây` (ảnh `<= 5MB`, tùy tốc độ Gemini API). |
| **NFR-PERF-03** | Hiệu năng | API xem cảnh báo tồn kho từ cache (`GET /ai/stock-alerts`) phản hồi `<= 200ms`; chạy phân tích LLM mới `<= 12 giây`. |
| **NFR-INT-01** | Toàn vẹn & Đồng thời | Khi 20 luồng đồng thời cùng gửi yêu cầu xuất 1 sản phẩm chỉ còn tồn `5` (mỗi luồng xuất `1`), đúng `5` luồng thành công (`201`), `15` luồng nhận `409 INSUFFICIENT_STOCK`, tồn kho cuối đúng bằng `0`, không xảy ra deadlock. |
| **NFR-INT-02** | Toàn vẹn | 100% giá trị tiền tệ dùng `DECIMAL(15,2)` / `BigDecimal`, không sai lệch làm tròn dấu phẩy động. |
| **NFR-SEC-01** | Bảo mật | Mật khẩu người dùng băm bằng `BCrypt` (strength `>= 10`); JWT ký bằng khóa bí mật tối thiểu 256-bit. |
| **NFR-SEC-02** | Bảo mật | File ảnh upload được kiểm tra dung lượng (`<= 10MB`), định dạng thực (magic bytes) và đổi tên lưu trữ sang UUID để ngăn Path Traversal / upload mã độc. |
| **NFR-SEC-03** | Bảo mật | Cấu hình CORS chặt chẽ theo domain Frontend (local & Cloud), truyền tải HTTPS ở môi trường Production, không lộ stack trace nội bộ trong response lỗi. |
| **NFR-REL-01** | Độ tin cậy AI | Cấu hình timeout rõ ràng (Vision `45s`, Alert `30s`), retry tối đa 1 lần cho lỗi 5xx/timeout; AI Feature 2 luôn trả kết quả hữu ích nhờ `RuleBasedAlertFallback` kể cả khi mất kết nối Gemini API. |
| **NFR-OPS-01** | Triển khai | Hệ thống dựng trọn gói trên máy mới bằng 1 lệnh `docker compose up --build` sau khi điền `.env`; Schema CSDL quản lý tự động bằng Flyway (`ddl-auto=validate`). |
| **NFR-OPS-02** | Triển khai Cloud | Container Backend tối ưu bộ nhớ (`-Xmx384m`) để vận hành ổn định trên gói Cloud phổ thông (Render/Railway 512MB RAM hoặc VPS). |

---

## CHƯƠNG 7: MA TRẬN TRUY VẾT YÊU CẦU & NGHIỆM THU (RTM)

| Nhóm Yêu cầu (SRS) | Tính năng (Plan) | Sprint | Endpoint chính | Bảng CSDL chính | Kịch bản kiểm thử nghiệm thu |
| :--- | :---: | :---: | :--- | :--- | :--- |
| `FR-AUTH-01..04`, `NFR-SEC-01` | `F01`, `F02` | Sprint 1 (T1) | `/auth/login`, `/auth/refresh`, `/users` | `users` | Login Admin/Staff, refresh token, Staff gọi API Admin nhận `403` |
| `FR-PROD-01..04`, `FR-SUPP-01` | `F03` | Sprint 1 (T2) | `/products`, `/suppliers` | `products`, `suppliers` | CRUD đầy đủ, trùng SKU trả `409`, tìm mờ `pg_trgm`, xóa mềm giữ lịch sử |
| `FR-RECV-01..04`, `FR-ISSU-01..03`, `FR-MOVE-01`, `NFR-INT-01` | `F04` | Sprint 1 (T2) & Sprint 3 (T6) | `/stock-receipts`, `/stock-issues`, `/stock-movements` | `stock_receipts*`, `stock_issues*`, `stock_movements` | Nhập tăng tồn, xuất giảm tồn, test 20 luồng đồng thời không âm kho, khớp sổ cái |
| `FR-AIV-01..05`, `NFR-SEC-02` | `F05` | Sprint 2 (T3–T4) | `/ai/receipts/scan`, `/ai/receipts/{id}/confirm` | `ai_scan_logs`, `stock_receipts*` | Test 10+ ảnh hóa đơn (rõ/mờ/sai loại), auto-match SP, tạo nhanh SP, chặn confirm trùng |
| `FR-AIA-01..04`, `NFR-REL-01` | `F06` | Sprint 2 (T4) | `/ai/stock-alerts`, `/ai/stock-alerts/analyze` | `ai_stock_alerts`, `v_product_sales_velocity_30d` | Test dữ liệu 30 ngày tăng đột biến, kiểm tra JSON Schema, ngắt API key kiểm tra Fallback |
| `FR-DASH-01..02`, `FR-MOVE-02` | `F07` | Sprint 3 (T5) | `/dashboard/summary`, `/stock-movements/adjust` | `products`, `stock_movements` | Kiểm tra Admin thấy giá vốn / Staff bị ẩn; kiểm kê sinh đúng `ADJUSTMENT_IN/OUT` |
| `NFR-OPS-01..02`, `NFR-SEC-03` | `F08` | Sprint 3 (T5–T6) | Toàn hệ thống (Docker & Cloud HTTPS) | Toàn bộ 10 bảng (Flyway) | Chạy `docker compose up` trên máy sạch; truy cập URL live trên Cloud test end-to-end |
