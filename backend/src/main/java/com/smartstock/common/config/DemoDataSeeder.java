package com.smartstock.common.config;

import com.smartstock.module.auth.entity.User;
import com.smartstock.module.auth.repository.UserRepository;
import com.smartstock.module.catalog.entity.Product;
import com.smartstock.module.catalog.entity.Supplier;
import com.smartstock.module.catalog.repository.ProductRepository;
import com.smartstock.module.catalog.repository.SupplierRepository;
import com.smartstock.module.inventory.entity.DocumentStatus;
import com.smartstock.module.inventory.entity.IssueType;
import com.smartstock.module.inventory.entity.MovementType;
import com.smartstock.module.inventory.entity.ReceiptSource;
import com.smartstock.module.inventory.entity.ReferenceType;
import com.smartstock.module.inventory.entity.StockIssue;
import com.smartstock.module.inventory.entity.StockIssueItem;
import com.smartstock.module.inventory.entity.StockReceipt;
import com.smartstock.module.inventory.entity.StockReceiptItem;
import com.smartstock.module.inventory.repository.StockIssueRepository;
import com.smartstock.module.inventory.repository.StockReceiptRepository;
import com.smartstock.module.inventory.service.DocumentCodeGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Opt-in, strictly idempotent 30-day realistic Vietnamese retail demo data seeder.
 * Disabled by default ({@code app.seed.demo-enabled=false}) so automated tests remain isolated.
 */
@Component
@Order(2)
@ConditionalOnProperty(name = "app.seed.demo-enabled", havingValue = "true", matchIfMissing = false)
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private static final String INSERT_MOVEMENT_SQL = """
            INSERT INTO stock_movements (
                product_id, movement_type, quantity_change, stock_before, stock_after,
                unit_price, reference_type, reference_id, reference_code, note, created_by, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String BACKDATE_RECEIPT_SQL = """
            UPDATE stock_receipts
            SET created_at = ?, updated_at = ?, confirmed_at = ?
            WHERE id = ?
            """;

    private static final String BACKDATE_ISSUE_SQL = """
            UPDATE stock_issues
            SET created_at = ?, updated_at = ?, confirmed_at = ?
            WHERE id = ?
            """;

    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final StockReceiptRepository stockReceiptRepository;
    private final StockIssueRepository stockIssueRepository;
    private final UserRepository userRepository;
    private final DocumentCodeGenerator documentCodeGenerator;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    public DemoDataSeeder(
            SupplierRepository supplierRepository,
            ProductRepository productRepository,
            StockReceiptRepository stockReceiptRepository,
            StockIssueRepository stockIssueRepository,
            UserRepository userRepository,
            DocumentCodeGenerator documentCodeGenerator,
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactionManager
    ) {
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.stockReceiptRepository = stockReceiptRepository;
        this.stockIssueRepository = stockIssueRepository;
        this.userRepository = userRepository;
        this.documentCodeGenerator = documentCodeGenerator;
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        seedDemoDataIfEmpty();
    }

    /**
     * Seeds 5 Vietnamese retail suppliers, 30 products, and 30 days of consistent receipts,
     * issues, and immutable {@code stock_movements} only when {@code products} is empty.
     */
    public void seedDemoDataIfEmpty() {
        transactionTemplate.executeWithoutResult(status -> doSeedIfEmpty());
    }

    private void doSeedIfEmpty() {
        if (productRepository.count() > 0) {
            log.info("DemoDataSeeder skipped: products table already contains data");
            return;
        }

        Optional<User> actorOpt = userRepository.findByUsernameIgnoreCase("admin")
                .or(() -> userRepository.findByUsernameIgnoreCase("staff"))
                .or(() -> userRepository.findAll().stream().findFirst());
        if (actorOpt.isEmpty()) {
            log.warn("DemoDataSeeder skipped: no user accounts exist to attribute demo records");
            return;
        }
        User actor = actorOpt.get();

        Map<String, Supplier> suppliersByCode = seedSuppliers();
        List<ProductSeedSpec> specs = buildProductSpecs();
        List<SeededProduct> seededProducts = seedProducts(specs, suppliersByCode);

        OffsetDateTime safeNow = OffsetDateTime.now(ZoneOffset.UTC);
        LocalDate today = safeNow.toLocalDate();
        OffsetDateTime todayStart = today.atStartOfDay(ZoneOffset.UTC).toOffsetDateTime();

        // Map dayOffset (0 = today, 29 = 29 days ago) -> receipt lines grouped by supplier code
        Map<Integer, Map<String, List<PlannedLine>>> receiptsByDay = new HashMap<>();
        // Map dayOffset (0..28) -> issue lines
        Map<Integer, List<PlannedLine>> issuesByDay = new HashMap<>();
        Map<Long, Integer> runningStock = new HashMap<>();

        for (int i = 0; i < seededProducts.size(); i++) {
            SeededProduct sp = seededProducts.get(i);
            ProductSeedSpec spec = sp.spec();
            runningStock.put(sp.product().getId(), 0);

            int totalSold = spec.prev23dSales() + spec.last7dSales();
            int wave2Qty = 0;
            if (spec.wave2RestockDay() != null && spec.endingStock() >= 10) {
                wave2Qty = Math.max(1, spec.endingStock() * 4 / 10);
                addReceiptLine(receiptsByDay, spec.wave2RestockDay(), spec.supplierCode(), sp.product(), wave2Qty);
            }
            int wave1Qty = totalSold + (spec.endingStock() - wave2Qty);
            if (wave1Qty > 0) {
                addReceiptLine(receiptsByDay, 29, spec.supplierCode(), sp.product(), wave1Qty);
            }

            // Previous 23-day window safely inside days 8..28 (strictly >= now - 30d and < now - 7d)
            int[] prevDaily = distributeUnits(spec.prev23dSales(), 21, i + 1);
            for (int d = 0; d < prevDaily.length; d++) {
                if (prevDaily[d] > 0) {
                    int dayOffset = 28 - d;
                    addIssueLine(issuesByDay, dayOffset, sp.product(), prevDaily[d]);
                }
            }

            // Recent 7-day window safely inside days 0..6 (strictly >= now - 7d)
            int[] recentDaily = distributeUnits(spec.last7dSales(), 7, i + 3);
            for (int d = 0; d < recentDaily.length; d++) {
                if (recentDaily[d] > 0) {
                    int dayOffset = 6 - d;
                    addIssueLine(issuesByDay, dayOffset, sp.product(), recentDaily[d]);
                }
            }
        }

        // Walk chronologically (day 29 -> day 0), receipts before issues each day
        int receiptSeq = 0;
        int issueSeq = 0;
        for (int dayOffset = 29; dayOffset >= 0; dayOffset--) {
            LocalDate docDate = today.minusDays(dayOffset);
            OffsetDateTime receiptTs = dayOffset == 0
                    ? (safeNow.isAfter(todayStart.plusMinutes(2)) ? safeNow.minusMinutes(2) : todayStart.plusSeconds(1))
                    : docDate.atTime(8, 30).atOffset(ZoneOffset.UTC);
            OffsetDateTime issueTs = dayOffset == 0
                    ? (safeNow.isAfter(todayStart.plusMinutes(1)) ? safeNow.minusMinutes(1) : todayStart.plusSeconds(2))
                    : docDate.atTime(14, 0).atOffset(ZoneOffset.UTC);

            Map<String, List<PlannedLine>> supplierMap = receiptsByDay.get(dayOffset);
            if (supplierMap != null) {
                for (Map.Entry<String, List<PlannedLine>> entry : supplierMap.entrySet()) {
                    Supplier supplier = suppliersByCode.get(entry.getKey());
                    List<PlannedLine> lines = entry.getValue();
                    persistConfirmedReceipt(supplier, docDate, receiptTs, lines, actor, runningStock, ++receiptSeq);
                }
            }

            List<PlannedLine> issueLines = issuesByDay.get(dayOffset);
            if (issueLines != null && !issueLines.isEmpty()) {
                persistConfirmedIssue(docDate, issueTs, issueLines, actor, runningStock, ++issueSeq);
            }
        }

        List<Product> toUpdate = new ArrayList<>(seededProducts.size());
        for (SeededProduct sp : seededProducts) {
            Product product = sp.product();
            product.setCurrentStock(runningStock.getOrDefault(product.getId(), 0));
            toUpdate.add(product);
        }
        productRepository.saveAll(toUpdate);

        log.info(
                "DemoDataSeeder completed: suppliers={} products={} receipts={} issues={}",
                suppliersByCode.size(),
                seededProducts.size(),
                receiptSeq,
                issueSeq
        );
    }

    private void persistConfirmedReceipt(
            Supplier supplier,
            LocalDate docDate,
            OffsetDateTime eventTs,
            List<PlannedLine> lines,
            User actor,
            Map<Long, Integer> runningStock,
            int seqLabel
    ) {
        String code = documentCodeGenerator.nextReceiptCode(docDate);
        BigDecimal totalAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        StockReceipt receipt = new StockReceipt(
                code,
                supplier,
                String.format("HD-DEMO-%04d", seqLabel),
                docDate,
                DocumentStatus.CONFIRMED,
                ReceiptSource.MANUAL,
                null,
                totalAmount,
                "Nhập hàng định kỳ dữ liệu mẫu",
                actor
        );
        receipt.setConfirmedBy(actor);
        receipt.setConfirmedAt(eventTs);

        for (PlannedLine line : lines) {
            BigDecimal unitPrice = money(line.product().getImportPrice());
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(line.quantity()))
                    .setScale(2, RoundingMode.HALF_UP);
            totalAmount = totalAmount.add(lineTotal);
            receipt.addItem(new StockReceiptItem(line.product(), line.quantity(), unitPrice, lineTotal, null, null));
        }
        receipt.setTotalAmount(totalAmount);

        StockReceipt saved = stockReceiptRepository.save(receipt);
        Timestamp eventSqlTs = Timestamp.from(eventTs.toInstant());
        jdbcTemplate.update(BACKDATE_RECEIPT_SQL, eventSqlTs, eventSqlTs, eventSqlTs, saved.getId());

        for (PlannedLine line : lines) {
            Product product = line.product();
            int before = runningStock.getOrDefault(product.getId(), 0);
            int after = before + line.quantity();
            runningStock.put(product.getId(), after);
            jdbcTemplate.update(
                    INSERT_MOVEMENT_SQL,
                    product.getId(),
                    MovementType.IN_RECEIPT.name(),
                    line.quantity(),
                    before,
                    after,
                    money(product.getImportPrice()),
                    ReferenceType.STOCK_RECEIPT.name(),
                    saved.getId(),
                    saved.getReceiptCode(),
                    "Nhập hàng dữ liệu mẫu từ " + supplier.getCode(),
                    actor.getId(),
                    eventSqlTs
            );
        }
    }

    private void persistConfirmedIssue(
            LocalDate docDate,
            OffsetDateTime eventTs,
            List<PlannedLine> lines,
            User actor,
            Map<Long, Integer> runningStock,
            int seqLabel
    ) {
        String code = documentCodeGenerator.nextIssueCode(docDate);
        BigDecimal totalAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        StockIssue issue = new StockIssue(
                code,
                IssueType.SALE,
                "Khách lẻ tại quầy",
                null,
                docDate,
                DocumentStatus.CONFIRMED,
                totalAmount,
                String.format("Xuất bán lẻ ngày %s (#%d)", docDate, seqLabel),
                actor
        );
        issue.setConfirmedBy(actor);
        issue.setConfirmedAt(eventTs);

        for (PlannedLine line : lines) {
            BigDecimal unitPrice = money(line.product().getSellPrice());
            BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(line.quantity()))
                    .setScale(2, RoundingMode.HALF_UP);
            totalAmount = totalAmount.add(lineTotal);
            issue.addItem(new StockIssueItem(line.product(), line.quantity(), unitPrice, lineTotal, null));
        }
        issue.setTotalAmount(totalAmount);

        StockIssue saved = stockIssueRepository.save(issue);
        Timestamp eventSqlTs = Timestamp.from(eventTs.toInstant());
        jdbcTemplate.update(BACKDATE_ISSUE_SQL, eventSqlTs, eventSqlTs, eventSqlTs, saved.getId());

        for (PlannedLine line : lines) {
            Product product = line.product();
            int before = runningStock.getOrDefault(product.getId(), 0);
            int after = before - line.quantity();
            if (after < 0) {
                throw new IllegalStateException("DemoDataSeeder stock went negative for SKU " + product.getSku());
            }
            runningStock.put(product.getId(), after);
            jdbcTemplate.update(
                    INSERT_MOVEMENT_SQL,
                    product.getId(),
                    MovementType.OUT_ISSUE.name(),
                    -line.quantity(),
                    before,
                    after,
                    money(product.getSellPrice()),
                    ReferenceType.STOCK_ISSUE.name(),
                    saved.getId(),
                    saved.getIssueCode(),
                    "Xuất bán lẻ dữ liệu mẫu",
                    actor.getId(),
                    eventSqlTs
            );
        }
    }

    private Map<String, Supplier> seedSuppliers() {
        List<Supplier> definitions = List.of(
                new Supplier(
                        "NCC-PEPSI",
                        "Công ty TNHH Nước Giải Khát Suntory PepsiCo VN",
                        "02838219437",
                        "orders@pepsico.vn",
                        "88 Đồng Khởi, Quận 1, TP.HCM",
                        "0300816663",
                        "Giao hàng đồ uống thứ 2 và thứ 5 hàng tuần"
                ),
                new Supplier(
                        "NCC-VINAMILK",
                        "Công ty Cổ phần Sữa Việt Nam (Vinamilk)",
                        "02854155555",
                        "banhang@vinamilk.com.vn",
                        "10 Tân Trào, Quận 7, TP.HCM",
                        "0300588569",
                        "Phân phối sữa tươi, sữa chua và sữa đặc"
                ),
                new Supplier(
                        "NCC-ACECOOK",
                        "Công ty Cổ phần Acecook Việt Nam",
                        "02838154064",
                        "cskh@acecookvietnam.com",
                        "Lô II-3, KCN Tân Bình, TP.HCM",
                        "0300808687",
                        "Mì ăn liền, phở và thực phẩm khô"
                ),
                new Supplier(
                        "NCC-UNILEVER",
                        "Công ty TNHH Quốc tế Unilever Việt Nam",
                        "02854135686",
                        "orders@unilever.com.vn",
                        "156 Nguyễn Lương Bằng, Quận 7, TP.HCM",
                        "0300762150",
                        "Hóa mỹ phẩm và chăm sóc gia đình"
                ),
                new Supplier(
                        "NCC-ORION",
                        "Công ty TNHH Thực phẩm Orion Vina",
                        "02743728212",
                        "sales@orion.vn",
                        "KCN Mỹ Phước 2, Bến Cát, Bình Dương",
                        "3700675372",
                        "Bánh kẹo và snack đóng gói"
                )
        );

        Map<String, Supplier> result = new LinkedHashMap<>();
        for (Supplier candidate : definitions) {
            Supplier saved = supplierRepository.findAll().stream()
                    .filter(s -> s.getCode().equalsIgnoreCase(candidate.getCode()))
                    .findFirst()
                    .orElseGet(() -> supplierRepository.save(candidate));
            result.put(saved.getCode(), saved);
        }
        return result;
    }

    private List<SeededProduct> seedProducts(List<ProductSeedSpec> specs, Map<String, Supplier> suppliers) {
        List<SeededProduct> seeded = new ArrayList<>(specs.size());
        for (ProductSeedSpec spec : specs) {
            if (!suppliers.containsKey(spec.supplierCode())) {
                throw new IllegalStateException("Missing supplier code in DemoDataSeeder: " + spec.supplierCode());
            }
            Product product = new Product(
                    spec.sku(),
                    spec.barcode(),
                    spec.name(),
                    spec.category(),
                    spec.unit(),
                    spec.importPrice(),
                    spec.sellPrice(),
                    spec.minStockThreshold(),
                    spec.description()
            );
            Product saved = productRepository.save(product);
            seeded.add(new SeededProduct(spec, saved));
        }
        return seeded;
    }

    private List<ProductSeedSpec> buildProductSpecs() {
        return List.of(
                // Đồ uống (NCC-PEPSI)
                spec("AQUA-500ML", "8934588012228", "Nước suối Aquafina 500ml", "Đồ uống", "chai", "3500.00", "5000.00", 30, "NCC-PEPSI", 138, 84, 16, null),
                spec("PEPSI-330ML", "8934588012112", "Nước ngọt Pepsi lon 330ml", "Đồ uống", "lon", "7200.00", "10000.00", 24, "NCC-PEPSI", 138, 49, 28, null),
                spec("STING-330ML", "8934588063053", "Nước tăng lực Sting Dâu 330ml", "Đồ uống", "chai", "7500.00", "11000.00", 24, "NCC-PEPSI", 138, 42, 0, null),
                spec("TEAPLUS-450ML", "8934588233074", "Trà Ô Long Tea+ Plus 450ml", "Đồ uống", "chai", "7200.00", "10000.00", 24, "NCC-PEPSI", 69, 21, 90, 0),
                spec("7UP-330ML", "8934588013119", "Nước ngọt 7Up lon 330ml", "Đồ uống", "lon", "7100.00", "10000.00", 24, "NCC-PEPSI", 46, 14, 72, 5),
                spec("REVIVE-500ML", "8934588122026", "Nước điện giải Revive Chanh Muối 500ml", "Đồ uống", "chai", "7800.00", "12000.00", 20, "NCC-PEPSI", 46, 14, 65, 11),

                // Sữa & Chế phẩm (NCC-VINAMILK)
                spec("VNM-180ML", "8934673101110", "Sữa tươi Vinamilk 100% ít đường 180ml", "Sữa & Chế phẩm", "hộp", "6200.00", "8500.00", 40, "NCC-VINAMILK", 184, 105, 22, null),
                spec("VNM-1L", "8934673102025", "Sữa tươi Vinamilk không đường 1L", "Sữa & Chế phẩm", "hộp", "27500.00", "34000.00", 15, "NCC-VINAMILK", 92, 28, 18, null),
                spec("VNM-SC-NHA", "8934673602129", "Sữa chua ăn Vinamilk Nha Đam 100g", "Sữa & Chế phẩm", "hộp", "5200.00", "7500.00", 30, "NCC-VINAMILK", 69, 21, 96, 1),
                spec("VNM-SC-TR", "8934673501118", "Sữa chua uống Probi 65ml lốc 5", "Sữa & Chế phẩm", "lốc", "19500.00", "25000.00", 12, "NCC-VINAMILK", 23, 7, 36, 7),
                spec("VNM-ONGTHO", "8934673401012", "Sữa đặc Ông Thọ lon 380g", "Sữa & Chế phẩm", "lon", "19000.00", "24000.00", 15, "NCC-VINAMILK", 46, 14, 52, 12),
                spec("VNM-SUADAU", "8934673301183", "Sữa đậu nành Fami nguyên chất 200ml", "Sữa & Chế phẩm", "hộp", "3800.00", "5500.00", 36, "NCC-VINAMILK", 69, 21, 108, 3),

                // Mì & Thực phẩm khô (NCC-ACECOOK)
                spec("HAOHAO-TC", "8934563138165", "Mì Hảo Hảo Tôm Chua Cay 75g", "Mì & Thực phẩm khô", "gói", "3600.00", "5000.00", 60, "NCC-ACECOOK", 230, 140, 28, null),
                spec("OMACHI-SB", "8936036021011", "Mì Omachi Xốt Bò Hầm 80g", "Mì & Thực phẩm khô", "gói", "7200.00", "9500.00", 30, "NCC-ACECOOK", 161, 49, 0, null),
                spec("PHO-DENHAT", "8934563201128", "Phở Đệ Nhất Bò 65g", "Mì & Thực phẩm khô", "gói", "6800.00", "9000.00", 24, "NCC-ACECOOK", 138, 42, 28, null),
                spec("MI-MODERN", "8934563195144", "Mì ly Modern Lẩu Thái Tôm 65g", "Mì & Thực phẩm khô", "ly", "8500.00", "12000.00", 20, "NCC-ACECOOK", 46, 14, 60, 2),
                spec("BUN-HANGNGA", "8934563310158", "Bún tươi Hằng Nga Giò Heo 75g", "Mì & Thực phẩm khô", "gói", "6200.00", "8500.00", 24, "NCC-ACECOOK", 46, 14, 68, 8),
                spec("CHAO-GA", "8934563412029", "Cháo ăn liền Gấu Đỏ Thịt Bằm 50g", "Mì & Thực phẩm khô", "gói", "3200.00", "4500.00", 30, "NCC-ACECOOK", 69, 21, 95, 13),

                // Hóa mỹ phẩm (NCC-UNILEVER)
                spec("OMO-3KG", "8934868142110", "Bột giặt Omo Matic cửa trên 3kg", "Hóa mỹ phẩm", "túi", "118000.00", "145000.00", 8, "NCC-UNILEVER", 46, 14, 11, null),
                spec("SUNLIGHT-750", "8934868113127", "Nước rửa chén Sunlight Chanh 750g", "Hóa mỹ phẩm", "chai", "24500.00", "31000.00", 12, "NCC-UNILEVER", 23, 7, 36, 4),
                spec("CLEAR-630", "8934868153215", "Dầu gội Clear Bạc Hà 630g", "Hóa mỹ phẩm", "chai", "135000.00", "168000.00", 8, "NCC-UNILEVER", 23, 7, 28, 9),
                spec("LIFEBUOY-850", "8934868161128", "Sữa tắm Lifebuoy Bảo Vệ Vượt Trội 850g", "Hóa mỹ phẩm", "chai", "122000.00", "152000.00", 8, "NCC-UNILEVER", 23, 7, 26, 6),
                spec("PS-180G", "8934868134054", "Kem đánh răng P/S Bảo Vệ 123 180g", "Hóa mỹ phẩm", "tuýp", "29000.00", "37000.00", 15, "NCC-UNILEVER", 23, 7, 45, 0),
                spec("COMFORT-1.8L", "8934868171189", "Nước xả vải Comfort Đậm Đặc 1.8L", "Hóa mỹ phẩm", "túi", "108000.00", "135000.00", 8, "NCC-UNILEVER", 23, 7, 30, 10),

                // Bánh kẹo (NCC-ORION)
                spec("CHOCOPIE-12", "8936036011128", "Bánh Choco-Pie Orion hộp 12 cái", "Bánh kẹo", "hộp", "48000.00", "60000.00", 12, "NCC-ORION", 46, 28, 5, null),
                spec("CUSTAS-12", "8936036012156", "Bánh bông lan Custas hộp 12 cái", "Bánh kẹo", "hộp", "44000.00", "56000.00", 12, "NCC-ORION", 23, 7, 34, 3),
                spec("OSTAR-90G", "8936036031010", "Snack khoai tây O'Star vị Tự nhiên 90g", "Bánh kẹo", "gói", "11500.00", "16000.00", 20, "NCC-ORION", 46, 14, 62, 6),
                spec("GOUTE-8P", "8936036041088", "Bánh quy mè giòn Goute hộp 8 gói", "Bánh kẹo", "hộp", "38000.00", "48000.00", 12, "NCC-ORION", 23, 7, 32, 1),
                spec("SWING-90G", "8936036032048", "Snack khoai tây Swing Bít tết 90g", "Bánh kẹo", "gói", "12000.00", "16500.00", 20, "NCC-ORION", 46, 14, 60, 8),
                spec("MARINEBOY-35", "8936036051025", "Bánh cá Marine Boy vị Rong biển 35g", "Bánh kẹo", "hộp", "9500.00", "13000.00", 24, "NCC-ORION", 46, 14, 70, 12)
        );
    }

    private ProductSeedSpec spec(
            String sku,
            String barcode,
            String name,
            String category,
            String unit,
            String importPrice,
            String sellPrice,
            int minStockThreshold,
            String supplierCode,
            int prev23dSales,
            int last7dSales,
            int endingStock,
            Integer wave2RestockDay
    ) {
        return new ProductSeedSpec(
                sku,
                barcode,
                name,
                category,
                unit,
                money(new BigDecimal(importPrice)),
                money(new BigDecimal(sellPrice)),
                minStockThreshold,
                "Dữ liệu mẫu bán lẻ — " + category,
                supplierCode,
                prev23dSales,
                last7dSales,
                endingStock,
                wave2RestockDay
        );
    }

    private int[] distributeUnits(int total, int dayCount, int seed) {
        int[] result = new int[dayCount];
        if (total <= 0 || dayCount <= 0) {
            return result;
        }
        int base = total / dayCount;
        int remainder = total % dayCount;
        for (int i = 0; i < dayCount; i++) {
            result[i] = base;
        }
        for (int r = 0; r < remainder; r++) {
            int idx = (seed + r * 3) % dayCount;
            result[idx]++;
        }
        if (base >= 2) {
            for (int i = 0; i + 1 < dayCount; i += 2) {
                if ((i + seed) % 3 == 0 && result[i] >= 2) {
                    result[i]--;
                    result[i + 1]++;
                }
            }
        }
        return result;
    }

    private void addReceiptLine(
            Map<Integer, Map<String, List<PlannedLine>>> receiptsByDay,
            int dayOffset,
            String supplierCode,
            Product product,
            int qty
    ) {
        receiptsByDay
                .computeIfAbsent(dayOffset, k -> new LinkedHashMap<>())
                .computeIfAbsent(supplierCode, k -> new ArrayList<>())
                .add(new PlannedLine(product, qty));
    }

    private void addIssueLine(
            Map<Integer, List<PlannedLine>> issuesByDay,
            int dayOffset,
            Product product,
            int qty
    ) {
        issuesByDay
                .computeIfAbsent(dayOffset, k -> new ArrayList<>())
                .add(new PlannedLine(product, qty));
    }

    private BigDecimal money(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private record ProductSeedSpec(
            String sku,
            String barcode,
            String name,
            String category,
            String unit,
            BigDecimal importPrice,
            BigDecimal sellPrice,
            int minStockThreshold,
            String description,
            String supplierCode,
            int prev23dSales,
            int last7dSales,
            int endingStock,
            Integer wave2RestockDay
    ) {
    }

    private record SeededProduct(ProductSeedSpec spec, Product product) {
    }

    private record PlannedLine(Product product, int quantity) {
    }
}
