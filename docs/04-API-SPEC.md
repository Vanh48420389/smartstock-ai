# 04 - REST API SPECIFICATION
## Hệ thống Quản lý Kho Bán lẻ Tích hợp AI — **SmartStock AI**

- **Base URL:** `/api/v1`
- **Content-Type mặc định:** `application/json; charset=UTF-8` (riêng endpoint upload ảnh sử dụng `multipart/form-data`)
- **Authentication:** `Authorization: Bearer <accessToken>` (ngoại trừ `/auth/login`, `/auth/refresh`)
- **Phân trang chuẩn:** `?page=0&size=20&sort=createdAt,desc`
- **Kiểu tiền tệ trong JSON:** Số thập phân chuẩn (`number`, tương ứng `BigDecimal` / `DECIMAL(15,2)`), đơn vị mặc định `VND`.

---

## 1. Bảng tổng hợp Endpoints

| Module | Method | Endpoint | Role | Mô tả |
| :--- | :---: | :--- | :---: | :--- |
| **Auth** | `POST` | `/api/v1/auth/login` | Public | Đăng nhập, lấy Access + Refresh JWT |
| | `POST` | `/api/v1/auth/refresh` | Public | Làm mới Access Token |
| | `GET` | `/api/v1/auth/me` | `ADMIN`, `STAFF` | Lấy thông tin người dùng hiện tại |
| **Users** | `GET` | `/api/v1/users` | `ADMIN` | Danh sách tài khoản nhân viên |
| | `POST` | `/api/v1/users` | `ADMIN` | Tạo tài khoản nhân viên mới |
| | `PATCH` | `/api/v1/users/{id}/status` | `ADMIN` | Khóa / mở khóa tài khoản |
| **Suppliers** | `GET` | `/api/v1/suppliers` | `ADMIN`, `STAFF` | Tìm kiếm & phân trang NCC |
| | `POST` | `/api/v1/suppliers` | `ADMIN`, `STAFF` | Tạo mới nhà cung cấp |
| | `PUT` | `/api/v1/suppliers/{id}` | `ADMIN` | Cập nhật thông tin NCC |
| | `DELETE` | `/api/v1/suppliers/{id}` | `ADMIN` | Vô hiệu hóa (xóa mềm) NCC |
| **Products** | `GET` | `/api/v1/products` | `ADMIN`, `STAFF` | Danh sách sản phẩm (lọc SKU, tên, lowStockOnly) |
| | `GET` | `/api/v1/products/{id}` | `ADMIN`, `STAFF` | Chi tiết 1 sản phẩm |
| | `POST` | `/api/v1/products` | `ADMIN`, `STAFF` | Tạo mới sản phẩm (bao gồm tạo nhanh từ AI Scan) |
| | `PUT` | `/api/v1/products/{id}` | `ADMIN`, `STAFF`* | Cập nhật sản phẩm (*`STAFF` không sửa được giá/ngưỡng) |
| | `DELETE` | `/api/v1/products/{id}` | `ADMIN` | Vô hiệu hóa (xóa mềm) sản phẩm |
| **Receipts** | `GET` | `/api/v1/stock-receipts` | `ADMIN`, `STAFF` | Danh sách phiếu nhập kho |
| | `GET` | `/api/v1/stock-receipts/{id}` | `ADMIN`, `STAFF` | Chi tiết phiếu nhập kho kèm danh sách mặt hàng |
| | `POST` | `/api/v1/stock-receipts` | `ADMIN`, `STAFF` | Tạo phiếu nhập thủ công (`DRAFT` hoặc `CONFIRMED`) |
| | `POST` | `/api/v1/stock-receipts/{id}/confirm` | `ADMIN`, `STAFF` | Xác nhận phiếu `DRAFT` → tăng tồn kho |
| | `POST` | `/api/v1/stock-receipts/{id}/cancel` | `ADMIN` (`STAFF` chỉ `DRAFT`) | Hủy phiếu nhập (nếu `CONFIRMED` sẽ trừ hoàn kho) |
| **Issues** | `GET` | `/api/v1/stock-issues` | `ADMIN`, `STAFF` | Danh sách phiếu xuất kho / bán hàng |
| | `GET` | `/api/v1/stock-issues/{id}` | `ADMIN`, `STAFF` | Chi tiết phiếu xuất kho |
| | `POST` | `/api/v1/stock-issues` | `ADMIN`, `STAFF` | Tạo & xác nhận phiếu xuất (có khóa chống âm kho) |
| | `POST` | `/api/v1/stock-issues/{id}/cancel` | `ADMIN` | Hủy phiếu xuất đã xác nhận → hoàn tồn kho |
| **Movements** | `GET` | `/api/v1/stock-movements` | `ADMIN`, `STAFF` | Tra cứu lịch sử biến động tồn kho |
| | `POST` | `/api/v1/stock-movements/adjust` | `ADMIN` | Điều chỉnh kiểm kê tồn kho thủ công |
| **Dashboard** | `GET` | `/api/v1/dashboard/summary` | `ADMIN`, `STAFF` | Tổng quan tồn kho, số SP sắp hết, nhập/xuất 7d |
| | `GET` | `/api/v1/dashboard/warehouse-replay` | `ADMIN`, `STAFF` | Dữ liệu tồn kho & biến động 7–30 ngày theo sản phẩm phục vụ mô phỏng Kho 3D Digital Twin (không chứa giá vốn) |
| **AI Vision** | `POST` | `/api/v1/ai/receipts/scan` | `ADMIN`, `STAFF` | Upload ảnh hóa đơn (`multipart/form-data`) → trích xuất Draft/Preview |
| | `GET` | `/api/v1/ai/receipts/{scanLogId}` | `ADMIN`, `STAFF` | Lấy lại bản nháp Draft/Preview của 1 lần quét |
| | `GET` | `/api/v1/ai/receipts/{scanLogId}/image` | `ADMIN`, `STAFF` | Tải/hiển thị ảnh hóa đơn gốc để đối chiếu |
| | `POST` | `/api/v1/ai/receipts/{scanLogId}/confirm` | `ADMIN`, `STAFF` | Xác nhận bản nháp sau khi user kiểm tra & map SP → lưu phiếu nhập |
| | `POST` | `/api/v1/ai/receipts/{scanLogId}/reject` | `ADMIN`, `STAFF` | Hủy bỏ bản nháp quét AI |
| | `GET` | `/api/v1/ai/receipts/logs` | `ADMIN`, `STAFF` | Lịch sử các lần quét AI (`STAFF` chỉ xem của mình) |
| **AI Alerts** | `GET` | `/api/v1/ai/stock-alerts` | `ADMIN`, `STAFF` | Lấy danh sách cảnh báo sắp hết hàng & giải thích AI mới nhất |
| | `POST` | `/api/v1/ai/stock-alerts/analyze` | `ADMIN`, `STAFF` | Chạy phân tích tổng hợp 30 ngày + gọi LLM giải thích & đề xuất nhập |
| | `PATCH` | `/api/v1/ai/stock-alerts/{alertId}/status` | `ADMIN`, `STAFF` | Cập nhật trạng thái xử lý cảnh báo (`ACKNOWLEDGED`/`ORDERED`/`DISMISSED`) |

---

## 2. Chi tiết Request & Response mẫu theo Module

### 2.1 Authentication (`/api/v1/auth`)

#### `POST /api/v1/auth/login`
**Request:**
```json
{
  "username": "admin",
  "password": "Password@123"
}
```

**Response (`200 OK`):**
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Đăng nhập thành công",
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
    "refreshToken": "eyJhbGciOiJIUzI1NiJ9...",
    "tokenType": "Bearer",
    "expiresInSeconds": 3600,
    "user": {
      "id": 1,
      "username": "admin",
      "fullName": "Nguyễn Văn An",
      "role": "ADMIN"
    }
  },
  "timestamp": "2026-12-09T15:15:00+07:00"
}
```

---

### 2.2 Danh mục Sản phẩm & Nhà cung cấp

#### `POST /api/v1/products` — Tạo mới sản phẩm
**Request:**
```json
{
  "sku": "AQUA-500ML",
  "barcode": "8934588012228",
  "name": "Nước suối Aquafina 500ml",
  "category": "Đồ uống",
  "unit": "chai",
  "importPrice": 3500.00,
  "sellPrice": 5000.00,
  "minStockThreshold": 30,
  "description": "Thùng 24 chai, bán lẻ theo chai"
}
```

**Response (`201 Created`):**
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Tạo sản phẩm thành công",
  "data": {
    "id": 12,
    "sku": "AQUA-500ML",
    "barcode": "8934588012228",
    "name": "Nước suối Aquafina 500ml",
    "category": "Đồ uống",
    "unit": "chai",
    "importPrice": 3500.00,
    "sellPrice": 5000.00,
    "currentStock": 0,
    "minStockThreshold": 30,
    "isLowStock": true,
    "isActive": true,
    "createdAt": "2026-12-09T15:16:00+07:00"
  },
  "timestamp": "2026-12-09T15:16:00+07:00"
}
```

#### `GET /api/v1/products?keyword=aqua&lowStockOnly=true&page=0&size=20`
- Hỗ trợ tìm kiếm mờ theo `sku`, `barcode`, `name` (sử dụng `ILIKE` / `pg_trgm`).
- `lowStockOnly=true` lọc nhanh các sản phẩm có `current_stock <= min_stock_threshold`.

#### `POST /api/v1/suppliers` — Tạo mới nhà cung cấp
**Request:**
```json
{
  "code": "NCC-PEPSI-HN",
  "name": "Công ty TNHH Nước Giải Khát Suntory PepsiCo VN",
  "phone": "02838219437",
  "email": "orders@pepsico.vn",
  "address": "88 Đồng Khởi, Quận 1, TP.HCM",
  "taxCode": "0300816663",
  "note": "Giao hàng thứ 2 và thứ 5 hàng tuần"
}
```

---

### 2.3 Quản lý Nhập kho (`/api/v1/stock-receipts`)

#### `POST /api/v1/stock-receipts` — Tạo phiếu nhập thủ công
**Request:**
```json
{
  "supplierId": 3,
  "invoiceNumber": "HD-001248",
  "receiptDate": "2026-12-09",
  "confirmImmediately": true,
  "updateProductImportPrice": true,
  "note": "Nhập hàng đợt đầu tuần",
  "items": [
    {
      "productId": 12,
      "quantity": 120,
      "unitPrice": 3450.00,
      "note": "5 thùng x 24 chai"
    },
    {
      "productId": 15,
      "quantity": 48,
      "unitPrice": 7200.00,
      "note": null
    }
  ]
}
```

**Response (`201 Created`):**
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Tạo và xác nhận phiếu nhập kho thành công",
  "data": {
    "id": 45,
    "receiptCode": "PN-20261209-0001",
    "supplierId": 3,
    "supplierName": "Công ty TNHH Nước Giải Khát Suntory PepsiCo VN",
    "invoiceNumber": "HD-001248",
    "receiptDate": "2026-12-09",
    "status": "CONFIRMED",
    "source": "MANUAL",
    "aiScanLogId": null,
    "totalAmount": 759600.00,
    "note": "Nhập hàng đợt đầu tuần",
    "confirmedBy": "Nguyễn Văn An",
    "confirmedAt": "2026-12-09T15:20:00+07:00",
    "items": [
      {
        "id": 101,
        "productId": 12,
        "sku": "AQUA-500ML",
        "productName": "Nước suối Aquafina 500ml",
        "unit": "chai",
        "quantity": 120,
        "unitPrice": 3450.00,
        "lineTotal": 414000.00
      },
      {
        "id": 102,
        "productId": 15,
        "sku": "COCA-330ML",
        "productName": "Nước ngọt Coca-Cola lon 330ml",
        "unit": "lon",
        "quantity": 48,
        "unitPrice": 7200.00,
        "lineTotal": 345600.00
      }
    ]
  },
  "timestamp": "2026-12-09T15:20:00+07:00"
}
```

---

### 2.4 Quản lý Xuất kho / Bán hàng (`/api/v1/stock-issues`)

#### `POST /api/v1/stock-issues` — Tạo & Xác nhận phiếu xuất kho (Chống âm kho)
**Request:**
```json
{
  "issueType": "SALE",
  "customerName": "Khách lẻ",
  "customerPhone": "0909123456",
  "issueDate": "2026-12-09",
  "note": "Bán lẻ tại quầy",
  "items": [
    {
      "productId": 12,
      "quantity": 10,
      "unitPrice": 5000.00
    }
  ]
}
```

**Response thành công (`201 Created`):**
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Xuất kho thành công",
  "data": {
    "id": 88,
    "issueCode": "PX-20261209-0014",
    "issueType": "SALE",
    "customerName": "Khách lẻ",
    "issueDate": "2026-12-09",
    "status": "CONFIRMED",
    "totalAmount": 50000.00,
    "items": [
      {
        "id": 210,
        "productId": 12,
        "sku": "AQUA-500ML",
        "productName": "Nước suối Aquafina 500ml",
        "unit": "chai",
        "quantity": 10,
        "unitPrice": 5000.00,
        "lineTotal": 50000.00
      }
    ],
    "createdAt": "2026-12-09T15:25:00+07:00"
  },
  "timestamp": "2026-12-09T15:25:00+07:00"
}
```

**Response lỗi không đủ tồn kho (`409 Conflict`):**
```json
{
  "success": false,
  "code": "INSUFFICIENT_STOCK",
  "message": "Không đủ tồn kho để xuất hàng cho 1 sản phẩm",
  "errors": [
    {
      "field": "items[0].quantity",
      "code": "STOCK_NOT_ENOUGH",
      "message": "Sản phẩm AQUA-500ML chỉ còn 6 chai, yêu cầu xuất 10 chai",
      "meta": {
        "productId": 12,
        "sku": "AQUA-500ML",
        "availableStock": 6,
        "requestedQuantity": 10
      }
    }
  ],
  "timestamp": "2026-12-09T15:25:02+07:00"
}
```

---

### 2.5 Lịch sử Biến động Tồn kho (`/api/v1/stock-movements`)

#### `GET /api/v1/stock-movements?productId=12&movementType=OUT_ISSUE&fromDate=2026-11-09&toDate=2026-12-09&page=0&size=20`
**Response (`200 OK`):**
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Lấy lịch sử biến động tồn kho thành công",
  "data": {
    "items": [
      {
        "id": 1054,
        "productId": 12,
        "sku": "AQUA-500ML",
        "productName": "Nước suối Aquafina 500ml",
        "movementType": "OUT_ISSUE",
        "quantityChange": -10,
        "stockBefore": 28,
        "stockAfter": 18,
        "unitPrice": 5000.00,
        "referenceType": "STOCK_ISSUE",
        "referenceId": 88,
        "referenceCode": "PX-20261209-0014",
        "note": "Bán lẻ tại quầy",
        "createdBy": "Trần Thị Bình",
        "createdAt": "2026-12-09T15:25:00+07:00"
      }
    ],
    "page": 0,
    "size": 20,
    "totalElements": 42,
    "totalPages": 3,
    "hasNext": true
  },
  "timestamp": "2026-12-09T15:26:00+07:00"
}
```

#### `POST /api/v1/stock-movements/adjust` — Điều chỉnh kiểm kê thủ công (`ADMIN`)
**Request:**
```json
{
  "productId": 12,
  "actualStock": 16,
  "note": "Kiểm kê cuối ngày: 2 chai bị móp vỡ khi vận chuyển"
}
```

---

### 2.6 AI Feature 1 — Nhập phiếu từ Ảnh chụp Hóa đơn (Vision + Human-in-the-loop)

#### `POST /api/v1/ai/receipts/scan` — Upload ảnh hóa đơn & trích xuất Draft/Preview
- **Content-Type:** `multipart/form-data`
- **Form fields:**
  - `file` *(required, binary)*: Ảnh hóa đơn (`image/jpeg`, `image/png`, `image/webp`, tối đa `10MB`).
  - `note` *(optional, string)*: Ghi chú đính kèm của nhân viên.

**cURL mẫu:**
```bash
curl -X POST "http://localhost:8080/api/v1/ai/receipts/scan" \
  -H "Authorization: Bearer <accessToken>" \
  -F "file=@/path/to/hoa-don-nhap.jpg;type=image/jpeg" \
  -F "note=Hóa đơn giao buổi sáng"
```

**Response (`200 OK` — Bản nháp Draft/Preview chưa lưu tồn kho):**
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Trích xuất hóa đơn thành công. Vui lòng kiểm tra và đối khớp sản phẩm trước khi xác nhận.",
  "data": {
    "scanLogId": 307,
    "status": "EXTRACTED",
    "imageUrl": "/api/v1/ai/receipts/307/image",
    "providerName": "GEMINI",
    "modelName": "gemini-2.5-flash",
    "latencyMs": 3420,
    "overallConfidence": 0.91,
    "extractedMeta": {
      "invoiceNumber": "HD-2026-0891",
      "invoiceDate": "2026-12-09",
      "currency": "VND",
      "extractedGrandTotal": 768000.00,
      "computedGrandTotal": 768000.00,
      "warnings": []
    },
    "supplierMatch": {
      "rawName": "CTY TNHH SUNTORY PEPSICO VN",
      "rawPhone": "02838219437",
      "rawTaxCode": "0300816663",
      "rawAddress": "88 Đồng Khởi, Q.1, TP.HCM",
      "matchStatus": "EXACT_MATCH",
      "matchScore": 1.0,
      "matchedSupplier": {
        "id": 3,
        "code": "NCC-PEPSI-HN",
        "name": "Công ty TNHH Nước Giải Khát Suntory PepsiCo VN"
      },
      "candidates": [
        {
          "id": 3,
          "code": "NCC-PEPSI-HN",
          "name": "Công ty TNHH Nước Giải Khát Suntory PepsiCo VN",
          "score": 1.0
        }
      ]
    },
    "items": [
      {
        "lineIndex": 0,
        "rawSku": "AQUA-500ML",
        "rawName": "Nuoc suoi Aquafina 500ml",
        "rawUnit": "chai",
        "quantity": 120,
        "unitPrice": 3500.00,
        "extractedLineTotal": 420000.00,
        "computedLineTotal": 420000.00,
        "confidence": 0.96,
        "warnings": [],
        "note": null,
        "matchStatus": "EXACT_MATCH",
        "matchedProduct": {
          "id": 12,
          "sku": "AQUA-500ML",
          "name": "Nước suối Aquafina 500ml",
          "unit": "chai",
          "currentStock": 18,
          "currentImportPrice": 3450.00
        },
        "candidates": [
          {
            "id": 12,
            "sku": "AQUA-500ML",
            "name": "Nước suối Aquafina 500ml",
            "unit": "chai",
            "score": 1.0
          }
        ]
      },
      {
        "lineIndex": 1,
        "rawSku": null,
        "rawName": "Trà Ô Long Tea+ Plus 455ml",
        "rawUnit": "chai",
        "quantity": 48,
        "unitPrice": 7250.00,
        "extractedLineTotal": 348000.00,
        "computedLineTotal": 348000.00,
        "confidence": 0.72,
        "warnings": ["LOW_CONFIDENCE", "PRODUCT_UNMATCHED"],
        "note": "Chữ in hơi mờ ở phần đơn giá",
        "matchStatus": "UNMATCHED",
        "matchedProduct": null,
        "candidates": [
          {
            "id": 19,
            "sku": "TEAPLUS-450",
            "name": "Trà Ô Long Tea+ 450ml",
            "unit": "chai",
            "score": 0.58
          }
        ]
      }
    ]
  },
  "timestamp": "2026-12-09T15:30:05+07:00"
}
```

**Response lỗi khi ảnh không hợp lệ (`422 Unprocessable Entity`):**
```json
{
  "success": false,
  "code": "AI_INVALID_DOCUMENT",
  "message": "Ảnh tải lên không phải hóa đơn nhập hàng hoặc quá mờ không thể đọc chữ. Vui lòng chụp lại rõ nét hơn.",
  "data": {
    "scanLogId": 308,
    "status": "FAILED"
  },
  "timestamp": "2026-12-09T15:31:00+07:00"
}
```

#### `POST /api/v1/ai/receipts/{scanLogId}/confirm` — Xác nhận bản nháp sau khi người dùng kiểm duyệt
Sau khi người dùng đã đối khớp sản phẩm (hoặc tạo mới sản phẩm cho dòng `UNMATCHED` qua `POST /api/v1/products`) và chỉnh sửa số lượng/đơn giá nếu cần:

**Request:**
```json
{
  "supplierId": 3,
  "invoiceNumber": "HD-2026-0891",
  "receiptDate": "2026-12-09",
  "saveAsDraft": false,
  "updateProductImportPrice": true,
  "note": "Đã đối chiếu đúng hóa đơn gốc",
  "items": [
    {
      "productId": 12,
      "quantity": 120,
      "unitPrice": 3500.00,
      "rawExtractedName": "Nuoc suoi Aquafina 500ml",
      "note": null
    },
    {
      "productId": 19,
      "quantity": 48,
      "unitPrice": 7250.00,
      "rawExtractedName": "Trà Ô Long Tea+ Plus 455ml",
      "note": "Đã kiểm tra lại giá đúng 7.250đ"
    }
  ]
}
```

**Response (`201 Created`):**
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Xác nhận phiếu nhập từ AI Scan thành công và đã cập nhật tồn kho",
  "data": {
    "id": 46,
    "receiptCode": "PN-20261209-0002",
    "supplierId": 3,
    "supplierName": "Công ty TNHH Nước Giải Khát Suntory PepsiCo VN",
    "invoiceNumber": "HD-2026-0891",
    "receiptDate": "2026-12-09",
    "status": "CONFIRMED",
    "source": "AI_SCAN",
    "aiScanLogId": 307,
    "totalAmount": 768000.00,
    "confirmedAt": "2026-12-09T15:33:12+07:00",
    "items": [
      {
        "id": 103,
        "productId": 12,
        "sku": "AQUA-500ML",
        "productName": "Nước suối Aquafina 500ml",
        "unit": "chai",
        "quantity": 120,
        "unitPrice": 3500.00,
        "lineTotal": 420000.00
      },
      {
        "id": 104,
        "productId": 19,
        "sku": "TEAPLUS-450",
        "productName": "Trà Ô Long Tea+ 450ml",
        "unit": "chai",
        "quantity": 48,
        "unitPrice": 7250.00,
        "lineTotal": 348000.00
      }
    ]
  },
  "timestamp": "2026-12-09T15:33:12+07:00"
}
```

---

### 2.7 AI Feature 2 — Cảnh báo & Giải thích Mặt hàng Sắp hết (LLM)

#### `POST /api/v1/ai/stock-alerts/analyze` — Kích hoạt tổng hợp 30 ngày & gọi LLM phân tích
**Request:**
```json
{
  "targetCoverDays": 14,
  "maxItems": 20,
  "forceRefresh": false
}
```

**Response (`200 OK`):**
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Phân tích cảnh báo tồn kho hoàn tất",
  "data": {
    "analysisBatchId": "c9a71c54-2b4e-4d19-9f07-7a913e8e21b0",
    "analyzedAt": "2026-12-09T15:40:00+07:00",
    "targetCoverDays": 14,
    "fromCache": false,
    "isFallback": false,
    "providerName": "GEMINI",
    "modelName": "gemini-2.5-flash",
    "executiveSummary": "Hiện có 2 mặt hàng cần ưu tiên nhập gấp, nổi bật là Nước suối Aquafina 500ml có sức bán 7 ngày gần nhất tăng đột biến +84% và dự kiến hết hàng trong vòng 2 ngày tới.",
    "summaryCounts": {
      "critical": 1,
      "high": 1,
      "medium": 0
    },
    "alerts": [
      {
        "alertId": 501,
        "productId": 12,
        "sku": "AQUA-500ML",
        "productName": "Nước suối Aquafina 500ml",
        "unit": "chai",
        "currentStock": 18,
        "minStockThreshold": 30,
        "metrics": {
          "soldLast7d": 84,
          "soldLast30d": 234,
          "avgDaily7d": 12.0,
          "avgDailyPrev23d": 6.52,
          "avgDaily30d": 7.8,
          "velocityChangePct": 84.05,
          "estimatedDaysLeft": 1.7
        },
        "urgencyLevel": "CRITICAL",
        "reasonCode": "SALES_SPIKE",
        "aiExplanation": "Tồn kho chỉ còn 18 chai (thấp hơn ngưỡng 30 chai). Trong 7 ngày qua, sản phẩm bán trung bình 12 chai/ngày, tăng đột biến +84% so với mức 6.5 chai/ngày trước đó; nếu giữ tốc độ này kho sẽ hết hàng sau khoảng 1.7 ngày.",
        "suggestedReorderQty": 150,
        "actionAdvice": "Đặt nhập gấp tối thiểu 150 chai (tương đương 6–7 thùng) trong hôm nay để đủ bán cho 14 ngày tới.",
        "alertStatus": "OPEN"
      },
      {
        "alertId": 502,
        "productId": 15,
        "sku": "COCA-330ML",
        "productName": "Nước ngọt Coca-Cola lon 330ml",
        "unit": "lon",
        "currentStock": 24,
        "minStockThreshold": 24,
        "metrics": {
          "soldLast7d": 49,
          "soldLast30d": 195,
          "avgDaily7d": 7.0,
          "avgDailyPrev23d": 6.35,
          "avgDaily30d": 6.5,
          "velocityChangePct": 10.24,
          "estimatedDaysLeft": 3.5
        },
        "urgencyLevel": "HIGH",
        "reasonCode": "BELOW_THRESHOLD_STEADY",
        "aiExplanation": "Tồn kho đã chạm ngưỡng tối thiểu 24 lon với sức bán ổn định khoảng 6.5–7 lon/ngày trong 30 ngày qua. Dự kiến kho sẽ hết hàng sau khoảng 3.5 ngày nữa.",
        "suggestedReorderQty": 80,
        "actionAdvice": "Lên đơn nhập khoảng 80–96 lon (3–4 thùng) trong 1–2 ngày tới.",
        "alertStatus": "OPEN"
      }
    ]
  },
  "timestamp": "2026-12-09T15:40:00+07:00"
}
```

#### `GET /api/v1/ai/stock-alerts?status=OPEN`
- Trả về batch cảnh báo mới nhất đã lưu trong `ai_stock_alerts` (phản hồi nhanh `< 200ms` mà không gọi lại LLM).

#### `PATCH /api/v1/ai/stock-alerts/{alertId}/status` — Đánh dấu đã xử lý cảnh báo
**Request:**
```json
{
  "alertStatus": "ORDERED"
}
```

**Response (`200 OK`):**
```json
{
  "success": true,
  "code": "SUCCESS",
  "message": "Cập nhật trạng thái cảnh báo thành công",
  "data": {
    "alertId": 501,
    "alertStatus": "ORDERED",
    "handledBy": "Nguyễn Văn An",
    "handledAt": "2026-12-09T15:45:00+07:00"
  },
  "timestamp": "2026-12-09T15:45:00+07:00"
}
```
