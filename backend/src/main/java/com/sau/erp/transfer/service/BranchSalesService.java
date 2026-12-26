package com.sau.erp.transfer.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.api.ApiError;
import com.sau.erp.common.csv.CsvReader;
import com.sau.erp.common.csv.CsvValues;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.text.TrFormat;
import com.sau.erp.stock.domain.MovementType;
import com.sau.erp.stock.domain.Product;
import com.sau.erp.stock.domain.StockMovement;
import com.sau.erp.stock.repository.StockMovementRepository;
import com.sau.erp.stock.service.BranchScope;
import com.sau.erp.stock.service.LotService;
import com.sau.erp.stock.service.ProductService;
import com.sau.erp.stock.service.StockService;
import com.sau.erp.transfer.dto.BranchSalesFileDto;
import com.sau.erp.user.service.CurrentUserService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Şubenin gün sonu satış dosyası (SUB-02). Dosya bütün olarak işlenir: bir satır hatalıysa hiçbiri yazılmaz. Aynı dosya
 * veya aynı şubenin aynı günü ikinci kez alınmaz, böylece stok bir kez düşer.
 */
@Service
@Transactional
public class BranchSalesService {

    static final List<String> COLUMNS = List.of("sube_kodu", "tarih", "urun_kodu", "miktar", "tutar");
    private static final int MAX_ROWS = 20_000;
    private static final int MAX_ERRORS = 50;
    private static final long LOCK = 7_310_016L;

    private record Row(int no, Long warehouseId, String warehouseCode, LocalDate day, Product product, BigDecimal quantity,
                       BigDecimal amount) {
    }

    private record Key(Long warehouseId, LocalDate day, Long productId) {
    }

    private final JdbcTemplate jdbc;
    private final ProductService products;
    private final StockService stock;
    private final LotService lots;
    private final StockMovementRepository movements;
    private final BranchScope scope;
    private final TransferProposalService proposals;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public BranchSalesService(JdbcTemplate jdbc, ProductService products, StockService stock, LotService lots,
                              StockMovementRepository movements, BranchScope scope, TransferProposalService proposals,
                              CurrentUserService currentUser, AuditService audit) {
        this.jdbc = jdbc;
        this.products = products;
        this.stock = stock;
        this.lots = lots;
        this.movements = movements;
        this.scope = scope;
        this.proposals = proposals;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    public BranchSalesFileDto upload(String fileName, byte[] content) {
        jdbc.query("select pg_advisory_xact_lock(?)", rs -> { }, LOCK); // aynı dosya iki sekmeden yüklenirse ikincisi bekler
        String hash = sha256(content);
        if (Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from branch_sales_file where sha256 = ?)",
                Boolean.class, hash))) {
            throw new BusinessException(ErrorCode.CONFLICT, "Bu dosya daha önce işlendi; stok ikinci kez düşülmedi (SUB-02)");
        }
        List<ApiError.FieldViolation> errors = new ArrayList<>();
        List<Row> rows = read(content, errors);
        failIfAny(errors);
        checkDaysAreNew(rows, errors);
        failIfAny(errors);

        Long userId = currentUser.currentUserId();
        String name = fileName == null || fileName.isBlank() ? "gun-sonu.csv" : fileName.substring(0, Math.min(255, fileName.length()));
        Long fileId = jdbc.queryForObject("insert into branch_sales_file (file_name, sha256, row_count, uploaded_by) "
                + "values (?, ?, ?, ?) returning id", Long.class, name, hash, rows.size(), userId);
        // Eski günün satışı önce düşer; parti seçimi satışın yapıldığı güne göre yapılır
        for (Row r : rows.stream().sorted(Comparator.comparing(Row::day).thenComparing(Row::no)).toList()) {
            sell(r, fileId, name, userId, errors);
        }
        failIfAny(errors);
        audit.record("BRANCH_SALES", fileId, "UPLOAD", null, Map.of("fileName", name, "rows", rows.size()), userId);
        proposals.refresh(LotService.today());
        return files(fileId).get(0);
    }

    private List<Row> read(byte[] content, List<ApiError.FieldViolation> errors) {
        List<CsvReader.Line> table = CsvReader.lines(content);
        if (table.size() < 2) {
            throw ValidationFailedException.of("file", "Dosyada satış satırı yok");
        }
        if (table.size() - 1 > MAX_ROWS) {
            throw ValidationFailedException.of("file", "Bir dosyada en fazla " + MAX_ROWS + " satır olabilir");
        }
        Map<String, Integer> index = new HashMap<>();
        List<String> header = table.get(0).cells();
        for (int i = 0; i < header.size(); i++) {
            index.put(CsvValues.header(header.get(i)), i);
        }
        List<String> missing = COLUMNS.stream().filter(c -> !index.containsKey(c)).toList();
        if (!missing.isEmpty()) {
            throw ValidationFailedException.of("file", "Eksik sütun: " + String.join(", ", missing) + ". Beklenen başlık: "
                    + String.join(";", COLUMNS));
        }
        Map<String, Long> branches = new HashMap<>();
        jdbc.query("select id, code from warehouse where kind = 'BRANCH' and is_active",
                rs -> { branches.put(rs.getString("code"), rs.getLong("id")); });
        Map<String, Product> known = new HashMap<>();
        Set<Key> seen = new HashSet<>();
        List<Row> rows = new ArrayList<>();
        for (int i = 1; i < table.size(); i++) {
            List<String> cells = table.get(i).cells();
            int no = table.get(i).no();
            try {
                Row r = row(no, c -> index.get(c) < cells.size() ? cells.get(index.get(c)) : "", branches, known);
                if (!seen.add(new Key(r.warehouseId(), r.day(), r.product().getId()))) {
                    throw new IllegalArgumentException("Aynı şube, gün ve ürün dosyada iki kez var");
                }
                rows.add(r);
            } catch (IllegalArgumentException e) {
                errors.add(new ApiError.FieldViolation("satir " + no, e.getMessage()));
            }
        }
        return rows;
    }

    private Row row(int no, UnaryOperator<String> cell, Map<String, Long> branches, Map<String, Product> known) {
        String branch = cell.apply("sube_kodu");
        Long warehouseId = branches.get(branch);
        if (warehouseId == null) {
            throw new IllegalArgumentException("Şube bulunamadı: '" + branch + "'");
        }
        if (!scope.canSee(warehouseId)) {
            throw new IllegalArgumentException(branch + " şubesi sizin yetki alanınızda değil");
        }
        LocalDate day = CsvValues.date(cell.apply("tarih"));
        if (day == null || day.isAfter(LotService.today())) {
            throw new IllegalArgumentException(day == null ? "Tarih boş" : "Satış tarihi gelecekte olamaz: " + TrFormat.date(day));
        }
        String code = cell.apply("urun_kodu");
        Product product = known.computeIfAbsent(code, c -> products.findActiveByCodeOrBarcode(c)
                .filter(Product::movesStock).orElse(null));
        if (product == null) {
            throw new IllegalArgumentException("Stok takipli ürün bulunamadı: '" + code + "'");
        }
        BigDecimal quantity = CsvValues.decimal(cell.apply("miktar"));
        if (quantity == null || quantity.signum() <= 0 || quantity.stripTrailingZeros().scale() > 4) {
            throw new IllegalArgumentException("Miktar sıfırdan büyük olmalı ve en fazla 4 ondalık içermelidir");
        }
        BigDecimal amount = CsvValues.decimal(cell.apply("tutar"));
        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException("Tutar boş veya eksi olamaz");
        }
        return new Row(no, warehouseId, branch, day, product, quantity, amount.setScale(2, RoundingMode.HALF_UP));
    }

    /** Aynı günün düzeltilmiş dosyası da ikinci kez alınmaz; fark sayımla düzeltilir. */
    private void checkDaysAreNew(List<Row> rows, List<ApiError.FieldViolation> errors) {
        Set<Key> days = new HashSet<>();
        for (Row r : rows) {
            if (days.add(new Key(r.warehouseId(), r.day(), null)) && Boolean.TRUE.equals(jdbc.queryForObject(
                    "select exists (select 1 from branch_sale where warehouse_id = ? and sale_date = ?)", Boolean.class,
                    r.warehouseId(), r.day()))) {
                errors.add(new ApiError.FieldViolation("satir " + r.no(), r.warehouseCode() + " şubesinin "
                        + TrFormat.date(r.day()) + " satışı daha önce alındı (SUB-02)"));
            }
        }
    }

    private void sell(Row r, Long fileId, String fileName, Long userId, List<ApiError.FieldViolation> errors) {
        try {
            stock.ensureAvailable(Map.of(r.product().getId(), r.quantity()), r.warehouseId());
            for (LotService.Share s : lots.allocate(r.product(), r.warehouseId(), r.quantity(), r.day(), null, null)) {
                String text = "Gün sonu satışı " + fileName;
                movements.save(StockMovement.manual(r.product().getId(), r.warehouseId(), r.day(), MovementType.SALE,
                        s.quantity().negate(), null, text, userId).withLot(s.lotId(), null));
            }
            jdbc.update("insert into branch_sale (file_id, warehouse_id, sale_date, product_id, quantity, amount_try) "
                    + "values (?, ?, ?, ?, ?, ?)", fileId, r.warehouseId(), r.day(), r.product().getId(), r.quantity(), r.amount());
        } catch (BusinessException e) {
            errors.add(new ApiError.FieldViolation("satir " + r.no(), r.warehouseCode() + ": " + e.getMessage()));
        }
    }

    private static void failIfAny(List<ApiError.FieldViolation> errors) {
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors.subList(0, Math.min(MAX_ERRORS, errors.size())));
        }
    }

    @Transactional(readOnly = true)
    public List<BranchSalesFileDto> files() {
        return files(null);
    }

    private List<BranchSalesFileDto> files(Long id) {
        Set<Long> visible = scope.visibleWarehouses();
        return jdbc.query("select f.id, f.file_name, f.uploaded_at, u.full_name, count(*) as row_count, min(s.sale_date) as first_day, "
                        + "max(s.sale_date) as last_day, string_agg(distinct w.name, ', ') as branches, sum(s.quantity) as quantity, "
                        + "sum(s.amount_try) as amount from branch_sales_file f join branch_sale s on s.file_id = f.id "
                        + "join warehouse w on w.id = s.warehouse_id left join app_user u on u.id = f.uploaded_by "
                        + "where (?::bigint is null or f.id = ?) and (? or w.id = any(?)) "
                        + "group by f.id, u.full_name order by f.id desc limit 100",
                (rs, n) -> new BranchSalesFileDto(rs.getLong("id"), rs.getString("file_name"),
                        rs.getTimestamp("uploaded_at").toInstant(), rs.getString("full_name"), rs.getInt("row_count"),
                        rs.getObject("first_day", LocalDate.class), rs.getObject("last_day", LocalDate.class),
                        rs.getString("branches"), rs.getBigDecimal("quantity"), rs.getBigDecimal("amount")),
                id, id, visible == null, visible == null ? new Long[0] : visible.toArray(Long[]::new));
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
