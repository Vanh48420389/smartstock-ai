# 01 - PRODUCT REQUIREMENTS DOCUMENT (PRD)
## Hệ thống Quản lý Kho Bán lẻ Tích hợp AI — **SmartStock AI**

- **Phiên bản tài liệu:** 1.0.0
- **Đối tượng sử dụng:** Cửa hàng bán lẻ, siêu thị mini, đại lý tạp hóa, kho hàng quy mô nhỏ & vừa (SME, 100 – 10.000 SKU).
- **Tech Stack mục tiêu:** Java Spring Boot 3.x (Gradle Kotlin DSL) • Spring Data JPA • Spring Security JWT • Spring AI / REST Client (Gemini / OpenRouter) • React + TypeScript + Tailwind CSS / Ant Design • PostgreSQL 16 • Docker Compose.

---

## 1. Tổng quan & Mục tiêu sản phẩm

### 1.1 Bài toán thực tế
Chủ cửa hàng và nhân viên kho nhỏ thường gặp 3 điểm nghẽn lớn trong vận hành hàng ngày:
1. **Nhập liệu hóa đơn thủ công chậm và dễ sai sót:** Mỗi lần nhà cung cấp (NCC) giao hàng kèm hóa đơn giấy hoặc phiếu giao hàng viết tay/in nhiệt, nhân viên phải gõ tay từng mặt hàng, số lượng, đơn giá vào phần mềm.
2. **Lệch tồn kho & âm kho khi bán hàng đồng thời:** Nhiều nhân viên cùng lập phiếu xuất/bán hàng dẫn đến trừ tồn kho sai, âm kho hoặc không truy vết được lịch sử biến động.
3. **Cảnh báo hết hàng thụ động, thiếu ngữ cảnh:** Các phần mềm truyền thống chỉ báo *"tồn < ngưỡng tối thiểu"* mà không giải thích nguyên nhân (bán tăng đột biến dịp lễ/cuối tuần hay do lâu chưa nhập), không ước lượng số ngày còn lại trước khi đứt hàng (stockout) và không gợi ý số lượng cần nhập.

### 1.2 Mục tiêu của SmartStock AI
- Xây dựng hệ thống quản lý kho gọn nhẹ, chính xác tuyệt đối về số liệu tồn kho (ACID transaction + cơ chế khóa chống âm kho).
- Tự động hóa khâu nhập liệu bằng **AI Vision (Human-in-the-loop)**: chụp/upload hóa đơn → bóc tách JSON → đối khớp sản phẩm trong kho → người dùng duyệt & chỉnh sửa → lưu phiếu nhập.
- Chủ động dự báo và giải thích đứt hàng bằng **AI LLM + Phân tích dữ liệu xuất bán 30 ngày**: tổng hợp số liệu tốc độ bán, giải thích bằng ngôn ngữ tự nhiên tiếng Việt và đề xuất số lượng đặt hàng (Reorder Quantity).

---

## 2. Phân quyền người dùng (RBAC)

Hệ thống áp dụng xác thực **JWT (Access Token + Refresh Token)** với 2 vai trò cố định:

| Nhóm chức năng | Quyền chi tiết | `ADMIN` (Chủ kho / Quản lý) | `STAFF` (Nhân viên kho) |
| :--- | :--- | :---: | :---: |
| **Tài khoản & Hệ thống** | Tạo / khóa / phân quyền tài khoản nhân viên | ✅ | ❌ |
| | Xem Dashboard tổng quan (giá trị tồn kho, doanh thu xuất) | ✅ | ⚠️ Chỉ xem số lượng tồn, ẩn tổng giá trị vốn |
| **Danh mục Sản phẩm** | Xem danh sách, tìm kiếm theo SKU/tên, xem tồn kho | ✅ | ✅ |
| | Tạo mới sản phẩm (bao gồm tạo nhanh khi duyệt hóa đơn AI) | ✅ | ✅ |
| | Chỉnh sửa thông tin cơ bản (tên, đơn vị tính) | ✅ | ✅ |
| | Chỉnh sửa giá nhập, giá bán, ngưỡng tồn tối thiểu | ✅ | ❌ |
| | Vô hiệu hóa / Xóa mềm sản phẩm (`is_active = false`) | ✅ | ❌ |
| **Nhà cung cấp (NCC)** | Xem danh sách, tìm kiếm NCC | ✅ | ✅ |
| | Tạo mới / Cập nhật NCC | ✅ | ✅ (chỉ tạo mới) |
| | Vô hiệu hóa / Xóa mềm NCC | ✅ | ❌ |
| **Phiếu Nhập kho** | Tạo phiếu nhập (thủ công hoặc từ AI Scan) ở trạng thái `DRAFT` | ✅ | ✅ |
| | Xác nhận phiếu nhập (`CONFIRMED`) → tăng tồn kho | ✅ | ✅ |
| | Hủy phiếu `DRAFT` của chính mình | ✅ | ✅ |
| | Hủy phiếu đã `CONFIRMED` (tạo bút toán đảo tồn kho) | ✅ | ❌ |
| **Phiếu Xuất / Bán hàng** | Tạo & xác nhận phiếu xuất kho → trừ tồn kho | ✅ | ✅ |
| | Hủy phiếu xuất đã `CONFIRMED` (hoàn tồn kho) | ✅ | ❌ |
| **Biến động tồn kho** | Xem lịch sử `stock_movements` theo sản phẩm / thời gian | ✅ | ✅ |
| | Điều chỉnh kiểm kê thủ công (`ADJUSTMENT_IN/OUT`) | ✅ | ❌ |
| **AI Feature 1 (Vision)** | Upload ảnh hóa đơn, xem bản nháp, map sản phẩm & xác nhận | ✅ | ✅ |
| | Xem toàn bộ lịch sử `ai_scan_logs`, token usage, lỗi AI | ✅ | ❌ (chỉ xem log của mình) |
| **AI Feature 2 (Alert)** | Xem danh sách cảnh báo sắp hết hàng & giải thích AI | ✅ | ✅ |
| | Kích hoạt chạy phân tích AI mới (Refresh / On-demand) | ✅ | ✅ (có rate limit) |
| | Đánh dấu cảnh báo đã xử lý (`ACKNOWLEDGED` / `ORDERED`) | ✅ | ✅ |

---

## 3. Phạm vi chức năng & Luồng nghiệp vụ chi tiết

### 3.1 Quản lý Danh mục (Master Data)
1. **Sản phẩm (`products`)**:
   - Thông tin bắt buộc: `sku` (duy nhất, tự động chuẩn hóa viết hoa, VD: `COCA-330ML`), `name`, `unit` (chai, lon, thùng, hộp, gói, cái...), `import_price` (`DECIMAL`), `sell_price` (`DECIMAL`), `min_stock_threshold` (ngưỡng cảnh báo tồn tối thiểu, `>= 0`).
   - Thông tin bổ sung: `category`, `barcode`, `current_stock` (mặc định `0`, **không cho phép sửa trực tiếp** từ API cập nhật sản phẩm — chỉ thay đổi thông qua phiếu nhập, phiếu xuất hoặc phiếu điều chỉnh kiểm kê), `is_active` (xóa mềm để bảo toàn lịch sử chứng từ).
   - Quy tắc nghiệp vụ:
     - Không cho phép xóa vật lý sản phẩm đã từng phát sinh chứng từ hoặc biến động tồn kho.
     - `sell_price` được cảnh báo trên UI nếu thấp hơn `import_price` (nhưng vẫn cho lưu trong trường hợp xả hàng).

2. **Nhà cung cấp (`suppliers`)**:
   - Thông tin: `code` (mã NCC duy nhất, VD: `NCC-001`), `name`, `phone`, `email`, `address`, `tax_code` (hỗ trợ AI đối khớp chính xác khi hóa đơn có MST), `note`, `is_active`.

---

### 3.2 Quản lý Nhập / Xuất & Tồn kho (Core Inventory Engine)

#### A. Luồng Phiếu Nhập kho (`stock_receipts`)
- **Trạng thái phiếu:** `DRAFT` → `CONFIRMED` → `CANCELLED` (chỉ Admin mới được hủy phiếu đã `CONFIRMED`, và chỉ hủy được nếu tồn kho hiện tại của tất cả mặt hàng trong phiếu đủ để trừ hoàn trả).
- **Nguồn tạo phiếu (`source`):** `MANUAL` (nhập tay) hoặc `AI_SCAN` (từ ảnh hóa đơn AI).
- **Xử lý khi xác nhận (`CONFIRMED`):**
  1. Mở Database Transaction (`@Transactional`).
  2. Khóa bi quan (`SELECT ... FOR UPDATE` theo thứ tự `product_id ASC` để tránh deadlock) toàn bộ các dòng `products` liên quan.
  3. Với mỗi dòng hàng (`stock_receipt_items`):
     - `stock_before = product.current_stock`
     - `stock_after = stock_before + item.quantity`
     - Cập nhật `product.current_stock = stock_after` và tùy chọn cập nhật `product.import_price` mới nhất (theo giá nhập trên phiếu nếu cờ `updateImportPrice = true`).
     - Ghi 1 bản ghi bất biến vào `stock_movements` (`movement_type = 'IN_RECEIPT'`, `quantity_change = +item.quantity`, `unit_price = item.unit_price`, `reference_type = 'STOCK_RECEIPT'`, `reference_id = receipt.id`).
  4. Tính lại `total_amount = SUM(quantity * unit_price)` ở phía Backend (không tin tưởng số tổng gửi từ Frontend).
  5. Chuyển trạng thái phiếu sang `CONFIRMED`, lưu `confirmed_by`, `confirmed_at`.

#### B. Luồng Phiếu Xuất kho / Bán hàng (`stock_issues`) — Chống âm kho
- **Trạng thái phiếu:** `CONFIRMED` (mặc định khi bán hàng nhanh) hoặc `DRAFT` → `CONFIRMED` → `CANCELLED`.
- **Cơ chế chống âm kho 3 lớp (Defense-in-Depth):**
  1. **Sắp xếp khóa tránh Deadlock:** Trước khi trừ kho, gom nhóm số lượng theo `product_id` (tránh trường hợp 1 phiếu chứa 2 dòng cùng 1 sản phẩm) và sắp xếp `product_id` tăng dần.
  2. **Pessimistic Write Lock (`FOR UPDATE`):** Trong cùng `@Transactional`, khóa các dòng `products` liên quan. Kiểm tra `product.current_stock >= requested_quantity` cho TẤT CẢ sản phẩm. Nếu có bất kỳ sản phẩm nào không đủ tồn → ném `InsufficientStockException` (HTTP `409 Conflict`), liệt kê rõ SKU, tồn hiện tại, số lượng yêu cầu → rollback toàn bộ transaction.
  3. **Database CHECK Constraint:** Ràng buộc cứng `CHECK (current_stock >= 0)` trên bảng `products` đảm bảo không có bất kỳ thao tác SQL nào có thể làm tồn kho âm.
- **Ghi nhận biến động:** Ghi `stock_movements` với `movement_type = 'OUT_ISSUE'`, `quantity_change = -item.quantity`, `unit_price = item.unit_price` (giá bán thực tế) để phục vụ thống kê tốc độ bán 30 ngày cho AI Feature 2.

#### C. Lịch sử Biến động Tồn kho (`stock_movements`)
- Thiết kế theo mô hình **Append-Only Ledger (Sổ cái bất biến)**: không bao giờ `UPDATE` hoặc `DELETE` bản ghi `stock_movements`. Mọi nghiệp vụ hủy phiếu hoặc điều chỉnh kiểm kê đều sinh ra bản ghi bù trừ mới (`CANCEL_RECEIPT`, `CANCEL_ISSUE`, `ADJUSTMENT_IN`, `ADJUSTMENT_OUT`).
- Luôn lưu kèm `stock_before` và `stock_after` giúp đối soát tồn kho tức thời mà không cần quét lại toàn bộ bảng từ đầu.

---

### 3.3 Tính năng AI 1 — Nhập phiếu từ Ảnh chụp Hóa đơn (Vision + Human-in-the-Loop)

> **Nguyên tắc vàng (Human-in-the-Loop):** AI **TUYỆT ĐỐI KHÔNG** tự động cộng tồn kho vào Database. AI chỉ đóng vai trò trợ lý số hóa dữ liệu thành bản nháp (`Draft/Preview`). Con người luôn là người kiểm duyệt cuối cùng trước khi commit dữ liệu vào kho.

#### Sơ đồ luồng nghiệp vụ

```mermaid
sequenceDiagram
    actor User as Nhân viên / Admin
    participant FE as React UI (Scan & Review)
    participant BE as Spring Boot Backend
    participant AI as Vision LLM (Gemini / OpenRouter)
    participant DB as PostgreSQL

    User->>FE: 1. Upload ảnh hóa đơn (JPG/PNG/WEBP, <= 10MB)
    FE->>BE: POST /api/v1/ai/receipts/scan (multipart/form-data)
    BE->>BE: 2. Validate định dạng, kích thước, lưu ảnh & tạo log (PROCESSING)
    BE->>DB: INSERT ai_scan_logs (status=PROCESSING)
    BE->>AI: 3. Gửi ảnh + System Prompt + JSON Schema nghiêm ngặt
    AI-->>BE: 4. Trả về Structured JSON (NCC, số HĐ, ngày, danh sách hàng)
    BE->>BE: 5. Validate JSON, tính toán lại lineTotal, phát hiện sai lệch cộng tiền
    BE->>DB: 6. Auto-matching NCC (tax_code/phone/name) & Sản phẩm (SKU/trigram name)
    BE->>DB: UPDATE ai_scan_logs (status=EXTRACTED, extracted_json, matched_preview_json)
    BE-->>FE: 7. Trả về Draft/Preview (kèm độ tin cậy & gợi ý match DB)

    Note over User,FE: GIAI ĐOẠN HUMAN-IN-THE-LOOP (KIỂM DUYỆT & ĐỐI KHỚP)
    User->>FE: 8. Xem ảnh gốc song song (Split-screen) với bảng dữ liệu trích xuất
    User->>FE: 9. Chọn NCC / Map từng dòng với Product DB (hoặc tạo nhanh Product mới)
    User->>FE: 10. Sửa số lượng / đơn giá nếu AI đọc nhầm (cảnh báo highlight đỏ/vàng)
    User->>FE: 11. Nhấn "Xác nhận nhập kho" (hoặc "Lưu nháp")

    FE->>BE: POST /api/v1/ai/receipts/{scanLogId}/confirm
    BE->>DB: 12. @Transactional: Tạo stock_receipts + items + tăng tồn kho + stock_movements
    BE->>DB: 13. UPDATE ai_scan_logs (status=CONFIRMED, linked_receipt_id)
    BE-->>FE: 14. Trả về Phiếu nhập kho đã xác nhận
```

#### Chi tiết các bước xử lý & Edge Cases
1. **Tiền xử lý ảnh & Validate đầu vào:**
   - Chỉ chấp nhận `image/jpeg`, `image/png`, `image/webp`; dung lượng tối đa `10 MB`.
   - Kiểm tra magic bytes (không chỉ tin phần mở rộng file).
   - Lưu ảnh gốc vào storage cục bộ (hoặc S3/MinIO) để hiển thị đối chiếu lại về sau.
2. **Trích xuất & Kiểm tra tính nhất quán số học (Post-Extraction Verification):**
   - Backend không tin hoàn toàn con số AI đọc. Với mỗi dòng: so sánh `quantity * unitPrice` với `lineTotal` AI đọc được. Nếu lệch > 1%, gắn cờ `warnings: ["LINE_TOTAL_MISMATCH"]` để Frontend tô vàng dòng đó cho nhân viên kiểm tra kỹ.
   - So sánh `SUM(lineTotal)` với `grandTotal` trên hóa đơn; nếu lệch, gắn cảnh báo `GRAND_TOTAL_MISMATCH`.
3. **Thuật toán Auto-Matching với Database:**
   - **Đối khớp Nhà cung cấp:** Ưu tiên (1) Khớp chính xác `tax_code` → (2) Khớp chính xác `phone` → (3) Fuzzy match tên NCC bằng PostgreSQL `pg_trgm` (`similarity >= 0.45`).
   - **Đối khớp Sản phẩm (theo từng dòng hàng):**
     - Ưu tiên 1: Khớp chính xác `sku` hoặc `barcode` (nếu hóa đơn có in mã) → `matchStatus = "EXACT_MATCH"` (độ tin cậy `1.0`).
     - Ưu tiên 2: Fuzzy search theo `name` (`pg_trgm` similarity) → nếu top-1 `>= 0.65` thì gợi ý tự chọn (`SUGGESTED_MATCH`), kèm top-3 ứng viên (`matchCandidates`) để người dùng đổi nhanh bằng dropdown.
     - Ưu tiên 3: Không tìm thấy ứng viên `>= 0.35` → `matchStatus = "UNMATCHED"` (UI hiển thị nút **"+ Tạo sản phẩm mới"** ngay tại dòng đó, mở modal điền sẵn tên, đơn vị tính, giá nhập từ AI).
4. **Trải nghiệm UI đối chiếu (Split-View Review):**
   - Bên trái: Ảnh hóa đơn gốc hỗ trợ zoom/xoay ảnh.
   - Bên phải: Form phiếu nhập dạng bảng có thể chỉnh sửa trực tiếp; dòng nào có `confidence < 0.75`, `UNMATCHED` hoặc `LINE_TOTAL_MISMATCH` được highlight nổi bật.
   - Nút **Xác nhận nhập kho** chỉ bật khi: đã chọn Nhà cung cấp hợp lệ, tất cả dòng hàng đều đã map vào `productId` hợp lệ, số lượng `> 0`, đơn giá `>= 0`.
5. **Xử lý lỗi AI / Ảnh mờ:**
   - Nếu ảnh không phải hóa đơn (`isValidInvoice = false`) hoặc quá mờ không đọc được chữ → AI trả về lý do cụ thể (`rejectionReason`), lưu `ai_scan_logs.status = 'FAILED'`, hiển thị thông báo hướng dẫn chụp lại rõ nét hơn hoặc chuyển sang nhập tay.
   - Chống submit trùng: Một `scanLogId` ở trạng thái `CONFIRMED` không thể confirm lần thứ 2 (trả về `409 Conflict`).

---

### 3.4 Tính năng AI 2 — Cảnh báo & Giải thích Mặt hàng Sắp hết (Analytics + LLM)

> **Nguyên tắc thiết kế (Compute First, Explain Second):** Toàn bộ phép tính tốc độ bán, số ngày còn lại và công thức tồn kho an toàn được **Backend tính toán chính xác bằng SQL/Java trước**. LLM nhận bảng dữ liệu đã tính sẵn để phân tích nguyên nhân, phát hiện bất thường (tăng đột biến, bán đều nhưng sát ngưỡng, hàng bán chậm nhưng tồn bằng 0...) và diễn giải dễ hiểu cho chủ cửa hàng.

#### Sơ đồ luồng tính toán & gọi LLM

```mermaid
flowchart TD
    A[Trigger: User bấm 'Phân tích AI' / Xem trang Cảnh báo] --> B[Backend truy vấn ứng viên sắp hết]
    B --> C[SQL tổng hợp stock_movements OUT_ISSUE trong 30 ngày]
    C --> D["Tính chỉ số định lượng (Java Service):
    • avgDaily7d, avgDaily30d
    • velocityChangePct (7d vs 30d)
    • peakDaySales (ngày bán cao nhất)
    • daysUntilStockout
    • baseSuggestedReorderQty"]
    D --> E{Có mặt hàng cần cảnh báo?}
    E -- Không --> F[Trả về danh sách rỗng + thông báo kho ổn định]
    E -- Có --> G[Đóng gói JSON Payload tối đa 20 SP ưu tiên cao nhất]
    G --> H[Gọi LLM với Prompt + Structured Output JSON Schema]
    H --> I{LLM thành công & đúng Schema?}
    I -- Có --> J[Validate productId & số liệu, lưu vào ai_stock_alerts]
    I -- Lỗi / Timeout --> K[Fallback: Sinh giải thích theo Rule-based định lượng]
    J --> L[Trả về Frontend: Danh sách cảnh báo + Biểu đồ tốc độ bán + Nút tạo phiếu nhập]
    K --> L
```

#### Công thức định lượng phía Backend (Deterministic Layer)
Với mỗi sản phẩm đang hoạt động (`is_active = true`), tính từ dữ liệu `stock_movements` (`movement_type = 'OUT_ISSUE'`) trong 30 ngày gần nhất (`[today - 29 days, today]`):

1. **Tổng lượng bán & Tốc độ bán:**
   - `sold_30d`: Tổng `ABS(quantity_change)` trong 30 ngày gần nhất.
   - `sold_7d`: Tổng `ABS(quantity_change)` trong 7 ngày gần nhất.
   - `sold_prev_23d = sold_30d - sold_7d`
   - `avg_daily_30d = sold_30d / 30.0`
   - `avg_daily_7d = sold_7d / 7.0`
   - `avg_daily_prev_23d = sold_prev_23d / 23.0`
2. **Chỉ số biến động tốc độ bán (Spike Detection):**
   - Nếu `avg_daily_prev_23d > 0`:
     `velocity_change_pct = ((avg_daily_7d - avg_daily_prev_23d) / avg_daily_prev_23d) * 100`
   - Nếu `avg_daily_prev_23d == 0` và `avg_daily_7d > 0`: gắn cờ `NEW_DEMAND_SPIKE`.
3. **Tốc độ tiêu thụ hiệu dụng (`effective_daily_rate`):**
   - Nếu đang có xu hướng tăng (`avg_daily_7d > avg_daily_30d`): `effective_daily_rate = 0.7 * avg_daily_7d + 0.3 * avg_daily_30d` (ưu tiên xu hướng gần đây để tránh đánh giá thấp nguy cơ hết hàng).
   - Ngược lại: `effective_daily_rate = avg_daily_30d`.
4. **Số ngày dự kiến hết hàng (`estimated_days_left`):**
   - Nếu `current_stock == 0`: `0.0` ngày.
   - Nếu `effective_daily_rate > 0`: `ROUND(current_stock / effective_daily_rate, 1)`.
   - Nếu `effective_daily_rate == 0`: `NULL` (hàng không phát sinh bán trong 30 ngày, nhưng vẫn có thể đang dưới ngưỡng tồn tối thiểu).
5. **Điều kiện lọt vào danh sách cảnh báo (Candidate Filter):**
   Một sản phẩm được đưa vào phân tích nếu thỏa **ít nhất 1** trong 2 điều kiện:
   - `current_stock <= min_stock_threshold` (đã chạm/dưới ngưỡng cấu hình), **HOẶC**
   - `estimated_days_left IS NOT NULL AND estimated_days_left <= 7.0` (dự báo đứt hàng trong 7 ngày tới dù hiện tại vẫn trên ngưỡng — cảnh báo sớm!).
6. **Số lượng nhập tham chiếu (`baseline_reorder_qty`):**
   - Giả định chu kỳ phủ hàng mục tiêu `targetCoverDays = 14` ngày (có thể tùy chọn qua query param, mặc định 14 ngày):
   - `target_stock = MAX(min_stock_threshold * 2, CEIL(effective_daily_rate * targetCoverDays))`
   - `baseline_reorder_qty = MAX(0, target_stock - current_stock)`

#### Vai trò của LLM trong AI Feature 2
- Tổng hợp ngữ cảnh toàn kho (`summary`: 1-2 câu tóm tắt tình hình chung cho chủ cửa hàng).
- Với từng sản phẩm trong danh sách cảnh báo, trả về theo JSON Schema cố định:
  - `urgencyLevel`: `CRITICAL` (hết hàng hoặc còn ≤ 2 ngày), `HIGH` (còn 3–5 ngày hoặc bán tăng đột biến > 50%), `MEDIUM` (còn 6–7 ngày hoặc dưới ngưỡng nhưng bán chậm).
  - `reasonCode`: `SALES_SPIKE`, `BELOW_THRESHOLD_STEADY`, `OUT_OF_STOCK`, `PROJECTED_STOCKOUT`, `SLOW_MOVING_LOW_STOCK`.
  - `explanation`: Giải thích tự nhiên bằng tiếng Việt dựa trên số liệu thực tế (VD: *"Nước suối Aquafina 500ml chỉ còn 18 chai (dưới ngưỡng 30). Trong 7 ngày qua bán trung bình 12 chai/ngày, tăng +85% so với mức 6.5 chai/ngày trước đó. Với đà này kho sẽ hết hàng sau khoảng 1.5 ngày."*).
  - `suggestedReorderQty`: Số lượng nhập đề xuất (làm tròn đẹp theo thực tế bán lẻ nếu phù hợp, VD: 120 hoặc 150, dựa trên `baseline_reorder_qty`).
  - `actionAdvice`: Hành động gợi ý ngắn gọn (VD: *"Liên hệ NCC đặt gấp trong hôm nay để kịp giao trước cuối tuần."*).
- **Caching & Chống lãng phí Token:** Kết quả phân tích được lưu trong bảng `ai_stock_alerts` với TTL cache (mặc định 6 giờ hoặc đến khi user bấm nút *"Phân tích lại bằng AI"* với rate-limit tối đa 1 lần / 5 phút).

---

## 4. Yêu cầu phi chức năng (Non-Functional Requirements)

| Hạng mục | Yêu cầu cụ thể |
| :--- | :--- |
| **Tính toàn vẹn dữ liệu** | Mọi thao tác thay đổi tồn kho phải nằm trong ACID Transaction, dùng `DECIMAL(15, 2)` cho mọi trường tiền tệ, không dùng `FLOAT`/`DOUBLE`. |
| **Chống đồng thời (Concurrency)** | 2 nhân viên xuất cùng 1 mặt hàng tại cùng mili-giây không bao giờ làm tồn kho âm (`PESSIMISTIC_WRITE` + `ORDER BY id ASC` + DB `CHECK`). |
| **Bảo mật** | Mật khẩu hash bằng `BCrypt` (cost >= 10), JWT ký HMAC-SHA256 (hoặc RSA), API Key của AI chỉ lưu ở Backend qua biến môi trường (không lộ ra Frontend), kiểm tra kích thước & MIME thật của ảnh upload. |
| **Khả năng chịu lỗi AI (Resilience)** | Timeout gọi AI API cấu hình rõ (Vision: 45s, Alert LLM: 30s), retry 1 lần khi gặp lỗi mạng/5xx tạm thời; AI Feature 2 có cơ chế **Rule-based Fallback** nếu LLM gặp sự cố. |
| **Hiệu năng** | API CRUD/Xuất nhập < 300ms (p95); API AI Vision < 15s; API AI Alert (cached) < 200ms, (fresh LLM) < 12s. |
| **Triển khai** | Đóng gói hoàn chỉnh với `docker-compose.yml` (PostgreSQL + Backend + Frontend) để chạy local hoặc triển khai VPS chỉ với 1 lệnh. |
