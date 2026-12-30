package com.sau.erp.migration;

import com.sau.erp.common.csv.CsvValues;
import com.sau.erp.audit.AuditService;
import com.sau.erp.common.csv.CsvReader;
import com.sau.erp.common.csv.CsvWriter;
import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.migration.MigrationDtos.BatchDto;
import com.sau.erp.migration.MigrationDtos.RowError;
import com.sau.erp.party.domain.LegalType;
import com.sau.erp.party.service.TaxIdValidator;
import com.sau.erp.user.service.CurrentUserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Eski sistemden veri geçişi (İş Analiz §8, GEC-01..06).
 * <ol>
 *   <li><b>Doğrulama (deneme):</b> dosya satır satır kontrol edilir; veritabanına yazılmaz, hata raporu döner.</li>
 *   <li><b>Aktarım:</b> yalnızca hiç hata yoksa ve tek transaction'da (ya hep ya hiç) yapılır.</li>
 *   <li><b>Mutabakat:</b> dosyanın kontrol toplamı ile veritabanına yazılanın toplamı karşılaştırılır;
 *       tutmazsa transaction geri alınır.</li>
 *   <li><b>Geri alma:</b> paketin kayıtları, kullanılmamışlarsa silinir (paket hiç aktarılmamış gibi).</li>
 * </ol>
 * Aynı dosya (SHA-256) ikinci kez aktarılamaz; bir carinin/ürün-deponun/hesabın ikinci açılış kaydı reddedilir.
 */
@Service
public class MigrationService {

    private static final Logger log = LoggerFactory.getLogger(MigrationService.class);
    static final int MAX_ROWS = 20_000;
    private static final int MAX_STORED_ERRORS = 1_000;
    private static final int MAX_RETURNED_ERRORS = 200;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public MigrationService(JdbcTemplate jdbc, PlatformTransactionManager txManager, CurrentUserService currentUser,
                            AuditService audit) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
        this.currentUser = currentUser;
        this.audit = audit;
    }

    // ================================================================== şablon

    public byte[] template(MigrationEntity entity) {
        return new CsvWriter().row(entity.columnNames()).row(entity.example()).bytes();
    }

    // ================================================================== doğrulama + aktarım

    public BatchDto run(MigrationEntity entity, String fileName, byte[] content, boolean dryRun) {
        if (content == null || content.length == 0) {
            throw ValidationFailedException.of("file", "Dosya boş");
        }
        String name = fileName == null || fileName.isBlank() ? "veri.csv" : fileName;
        String sha = sha256(content);
        Long userId = currentUser.currentUserId();
        List<Rec> records = read(entity, content);

        if (!dryRun) {
            List<Long> previous = jdbc.queryForList("select id from migration_batch where file_sha256 = ? and entity = ? "
                    + "and status = 'IMPORTED'", Long.class, sha, entity.name());
            if (!previous.isEmpty()) {
                throw new BusinessException(ErrorCode.CONFLICT,
                        "Bu dosya daha önce aktarıldı (paket #" + previous.get(0) + "). Önce o paketi geri alın.");
            }
        }

        Prepared p = prepare(entity, records);
        if (dryRun || !p.errors.isEmpty()) {
            String status = p.errors.isEmpty() ? "VALIDATED" : "FAILED";
            String msg = p.errors.isEmpty() ? null
                    : p.errorRows() + " satırda hata var; hiçbir kayıt aktarılmadı. Düzeltip yeniden deneyin.";
            Long id = tx.execute(s -> saveBatch(entity, name, sha, dryRun, status, records.size(),
                    records.size() - p.errorRows(), p, msg, userId));
            log.info("Veri geçişi {} {}: {} satır, {} hata (paket #{})", dryRun ? "denemesi" : "reddedildi",
                    entity, records.size(), p.errors.size(), id);
            return get(id);
        }

        try {
            Long id = tx.execute(s -> {
                // Aynı anda iki aktarım (ör. iki sekmeden aynı dosya) birbirini görmeden açılış kaydı çoğaltmasın:
                // aktarımlar sıraya girer, kilit alındıktan sonra tekrar kontrolü ve doğrulama yeniden yapılır.
                lock();
                Integer again = jdbc.queryForObject("select count(*) from migration_batch where file_sha256 = ? "
                        + "and entity = ? and status = 'IMPORTED'", Integer.class, sha, entity.name());
                if (again != null && again > 0) {
                    throw new BusinessException(ErrorCode.CONFLICT, "Bu dosya az önce başka bir oturumda aktarıldı");
                }
                Prepared fresh = prepare(entity, records);
                if (!fresh.errors.isEmpty()) {
                    RowError e = fresh.errors.get(0);
                    throw new BusinessException(ErrorCode.CONFLICT, "Veriler doğrulamadan sonra değişti (satır "
                            + e.rowNo() + ": " + e.message() + "). Yeniden doğrulayın.");
                }
                Long batchId = saveBatch(entity, name, sha, false, "IMPORTED", records.size(), records.size(), fresh, null, userId);
                apply(entity, fresh, batchId, userId);
                BigDecimal target = targetTotal(entity, batchId);
                if (target.compareTo(p.sourceTotal) != 0) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Mutabakat tutmadı: dosya "
                            + p.sourceTotal.toPlainString() + ", veritabanı " + target.toPlainString() + ". Aktarım geri alındı.");
                }
                jdbc.update("update migration_batch set target_control_total = ?, finished_at = now() where id = ?",
                        target, batchId);
                audit.record("MIGRATION_BATCH", batchId, "IMPORT", null, Map.of("entity", entity.name(),
                        "file", name, "rows", records.size(), "controlTotal", target), userId);
                return batchId;
            });
            log.info("Veri geçişi tamamlandı: {} {} satır (paket #{})", entity, records.size(), id);
            return get(id);
        } catch (BusinessException | DataAccessException e) {
            String msg = e instanceof BusinessException ? e.getMessage()
                    : "Veritabanı kayıt sırasında hata verdi; aktarım geri alındı: " + rootMessage(e);
            log.warn("Veri geçişi başarısız ({}): {}", entity, msg);
            Long id = tx.execute(s -> saveBatch(entity, name, sha, false, "FAILED", records.size(), 0, p, msg, userId));
            return get(id);
        }
    }

    // ================================================================== geri alma

    public BatchDto rollback(Long id) {
        Long userId = currentUser.currentUserId();
        try {
            tx.executeWithoutResult(s -> {
                lock();
                Map<String, Object> b = jdbc.queryForList("select entity, status from migration_batch where id = ? for update", id)
                        .stream().findFirst().orElseThrow(() -> new NotFoundException("Aktarım paketi", id));
                if (!"IMPORTED".equals(b.get("status"))) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Yalnızca aktarılmış paket geri alınabilir");
                }
                MigrationEntity entity = MigrationEntity.valueOf((String) b.get("entity"));
                checkRollbackSafe(entity, id);
                jdbc.update("delete from party_transaction where migration_batch_id = ?", id);
                jdbc.update("delete from stock_movement where migration_batch_id = ?", id);
                jdbc.update("delete from stock_lot l where not exists (select 1 from stock_movement m where m.lot_id = l.id) "
                        + "and not exists (select 1 from despatch_line d where d.lot_id = l.id)");
                jdbc.update("delete from treasury_movement where migration_batch_id = ?", id);
                jdbc.update("delete from product where migration_batch_id = ?", id);
                jdbc.update("delete from party where migration_batch_id = ?", id);
                jdbc.update("update migration_batch set status = 'ROLLED_BACK', rolled_back_at = now(), rolled_back_by = ? "
                        + "where id = ?", userId, id);
                audit.record("MIGRATION_BATCH", id, "ROLLBACK", Map.of("status", "IMPORTED"),
                        Map.of("status", "ROLLED_BACK"), userId);
            });
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "Aktarılan kayıtlar artık kullanılıyor (fatura, hareket vb.); paket geri alınamaz.");
        }
        log.info("Veri geçişi paketi geri alındı: #{}", id);
        return get(id);
    }

    /** Aktarım ve geri almaları sıraya sokan transaction kilidi (PostgreSQL advisory lock). */
    private void lock() {
        jdbc.queryForList("select pg_advisory_xact_lock(?)", 7_215_903_001L);
    }

    private void checkRollbackSafe(MigrationEntity entity, Long id) {
        if (entity == MigrationEntity.STOCK_OPENING) {
            Integer negative = jdbc.queryForObject("""
                    select count(*) from (
                      select m.product_id, m.warehouse_id from stock_movement m
                      where (m.product_id, m.warehouse_id) in
                            (select product_id, warehouse_id from stock_movement where migration_batch_id = ?)
                      group by m.product_id, m.warehouse_id, m.lot_id
                      having sum(case when m.migration_batch_id = ? then 0 else m.quantity end) < 0) x
                    """, Integer.class, id, id);
            if (negative != null && negative > 0) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "Geri alma " + negative
                        + " ürün/depo stoğunu eksiye düşürür (açılış stoğundan çıkış yapılmış); paket geri alınamaz.");
            }
        }
        if (entity == MigrationEntity.TREASURY_OPENING) {
            Integer negative = jdbc.queryForObject("""
                    select count(*) from (
                      select a.id from treasury_account a join treasury_movement m on m.treasury_account_id = a.id
                      where a.account_type = 'CASH' and a.id in
                            (select treasury_account_id from treasury_movement where migration_batch_id = ?)
                      group by a.id
                      having sum(case when m.migration_batch_id = ? then 0 else m.amount_in - m.amount_out end) < 0) x
                    """, Integer.class, id, id);
            if (negative != null && negative > 0) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "Geri alma kasa bakiyesini eksiye düşürür (açılış tutarından ödeme yapılmış); paket geri alınamaz.");
            }
        }
    }

    // ================================================================== sorgular

    public List<BatchDto> list() {
        return jdbc.query("select * from migration_batch order by id desc limit 100", (rs, n) -> toDto(rs, List.of()));
    }

    public BatchDto get(Long id) {
        List<RowError> errors = jdbc.query("select row_no, field, message from migration_error where migration_batch_id = ? "
                        + "order by row_no, id limit " + MAX_RETURNED_ERRORS,
                (rs, n) -> new RowError(rs.getInt("row_no"), rs.getString("field"), rs.getString("message")), id);
        return jdbc.query("select * from migration_batch where id = ?", (rs, n) -> toDto(rs, errors), id)
                .stream().findFirst().orElseThrow(() -> new NotFoundException("Aktarım paketi", id));
    }

    private static BatchDto toDto(java.sql.ResultSet rs, List<RowError> errors) throws java.sql.SQLException {
        MigrationEntity e = MigrationEntity.valueOf(rs.getString("entity"));
        return new BatchDto(rs.getLong("id"), e, e.label(), rs.getString("file_name"), rs.getString("file_sha256"),
                rs.getBoolean("dry_run"), rs.getString("status"), rs.getInt("row_count"), rs.getInt("success_count"),
                rs.getInt("error_count"), e.controlTotal(), rs.getBigDecimal("source_control_total"),
                rs.getBigDecimal("target_control_total"), rs.getString("failure_message"),
                rs.getObject("started_at", OffsetDateTime.class), rs.getObject("finished_at", OffsetDateTime.class),
                rs.getObject("rolled_back_at", OffsetDateTime.class), errors);
    }

    // ================================================================== dosya okuma

    /** Bir veri satırı: dosyadaki satır numarası ve sütun adı → değer. */
    record Rec(int rowNo, Map<String, String> values, String raw) {
        String get(String column) {
            String v = values.get(column);
            return v == null || v.isBlank() ? null : v.trim();
        }
    }

    private List<Rec> read(MigrationEntity entity, byte[] content) {
        List<CsvReader.Line> rows = CsvReader.lines(content);
        if (rows.size() < 2) {
            throw ValidationFailedException.of("file", "Dosyada başlık satırı ve en az bir veri satırı olmalıdır");
        }
        if (rows.size() - 1 > MAX_ROWS) {
            throw ValidationFailedException.of("file", "Bir dosyada en fazla " + MAX_ROWS + " satır aktarılabilir");
        }
        List<String> header = rows.get(0).cells().stream().map(CsvValues::header).toList();
        List<String> missing = entity.requiredColumns().stream().filter(c -> !header.contains(c)).toList();
        if (!missing.isEmpty()) {
            throw ValidationFailedException.of("file", "Eksik sütun(lar): " + String.join(", ", missing)
                    + ". Şablonu indirip kullanın.");
        }
        List<Rec> records = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> cells = rows.get(i).cells();
            Map<String, String> values = new HashMap<>();
            for (int c = 0; c < header.size() && c < cells.size(); c++) {
                values.put(header.get(c), cells.get(c));
            }
            String raw = String.join(";", cells);
            records.add(new Rec(rows.get(i).no(), values, raw.length() > 1000 ? raw.substring(0, 1000) : raw));
        }
        return records;
    }

    // ================================================================== hazırlık (doğrulama)

    /** Doğrulanmış satırlar, hatalar ve dosya kontrol toplamı. */
    static final class Prepared {
        final List<Object> items = new ArrayList<>();
        final List<RowError> errors = new ArrayList<>();
        final Map<Integer, String> rawByRow = new HashMap<>();
        BigDecimal sourceTotal = BigDecimal.ZERO;

        void error(Rec r, String field, String message) {
            errors.add(new RowError(r.rowNo(), field, message));
            rawByRow.putIfAbsent(r.rowNo(), r.raw());
        }

        int errorRows() {
            return (int) errors.stream().map(RowError::rowNo).distinct().count();
        }
    }

    record PartyRow(String code, String role, LegalType legalType, String title, String firstName, String lastName,
                    String taxId, String taxOffice, String currency, int termDays, BigDecimal riskLimit, String email,
                    String phone) {
    }

    record ProductRow(String code, String name, String type, long unitId, long vatRateId, String barcode,
                      BigDecimal purchasePrice, BigDecimal salesPrice, String currency, boolean trackStock,
                      BigDecimal minStock, String expiryKind) {
    }

    record PartyOpeningRow(long partyId, LocalDate date, LocalDate dueDate, BigDecimal debit, BigDecimal credit,
                           String currency, BigDecimal rate, BigDecimal debitTry, BigDecimal creditTry, String description) {
    }

    record StockOpeningRow(long productId, long warehouseId, LocalDate date, BigDecimal quantity, BigDecimal unitCost,
                           String lotNo, LocalDate expiryDate) {
    }

    record TreasuryOpeningRow(long accountId, LocalDate date, BigDecimal amount, String description) {
    }

    private Prepared prepare(MigrationEntity entity, List<Rec> records) {
        Prepared p = new Prepared();
        Set<String> currencies = new HashSet<>(jdbc.queryForList("select code from currency", String.class));
        switch (entity) {
            case PARTY -> prepareParties(records, p, currencies);
            case PRODUCT -> prepareProducts(records, p, currencies);
            case PARTY_OPENING -> preparePartyOpenings(records, p, currencies);
            case STOCK_OPENING -> prepareStockOpenings(records, p);
            case TREASURY_OPENING -> prepareTreasuryOpenings(records, p);
        }
        return p;
    }

    private void prepareParties(List<Rec> records, Prepared p, Set<String> currencies) {
        Set<String> existingCodes = new HashSet<>(jdbc.queryForList("select code from party", String.class));
        Set<String> existingTaxIds = new HashSet<>(jdbc.queryForList(
                "select tax_id from party where tax_id <> '11111111111'", String.class));
        Set<String> fileCodes = new HashSet<>();
        Set<String> fileTaxIds = new HashSet<>();
        for (Rec r : records) {
            int before = p.errors.size();
            String code = r.get("kod");
            if (code == null) p.error(r, "kod", "Cari kodu zorunludur");
            else if (code.length() > 30) p.error(r, "kod", "Cari kodu en fazla 30 karakter olabilir");
            else if (existingCodes.contains(code)) p.error(r, "kod", "Bu kodla bir cari zaten var");
            else if (!fileCodes.add(code)) p.error(r, "kod", "Kod dosyada birden fazla kez geçiyor");

            String role = switch (r.get("rol") == null ? "" : CsvValues.key(r.get("rol"))) {
                case "MUSTERI", "CUSTOMER" -> "CUSTOMER";
                case "TEDARIKCI", "SUPPLIER" -> "SUPPLIER";
                case "IKISI", "HER_IKISI", "BOTH" -> "BOTH";
                default -> null;
            };
            if (role == null) p.error(r, "rol", "Rol MUSTERI, TEDARIKCI veya IKISI olmalıdır");
            LegalType type = switch (r.get("tip") == null ? "" : CsvValues.key(r.get("tip"))) {
                case "TUZEL", "CORPORATE" -> LegalType.CORPORATE;
                case "GERCEK", "INDIVIDUAL" -> LegalType.INDIVIDUAL;
                default -> null;
            };
            if (type == null) p.error(r, "tip", "Tip TUZEL veya GERCEK olmalıdır");

            String taxId = r.get("vkn_tckn");
            if (type != null) {
                String msg = TaxIdValidator.validate(type, taxId);
                if (msg != null) p.error(r, "vkn_tckn", msg);
                else if (!"11111111111".equals(taxId)) {
                    if (existingTaxIds.contains(taxId)) p.error(r, "vkn_tckn", "Bu VKN/TCKN ile bir cari zaten var");
                    else if (!fileTaxIds.add(taxId)) p.error(r, "vkn_tckn", "VKN/TCKN dosyada birden fazla kez geçiyor");
                }
                if (type == LegalType.CORPORATE && r.get("unvan") == null) p.error(r, "unvan", "Tüzel kişide unvan zorunludur");
                if (type == LegalType.INDIVIDUAL && (r.get("ad") == null || r.get("soyad") == null)) {
                    p.error(r, "ad", "Gerçek kişide ad ve soyad zorunludur");
                }
            }
            maxLen(p, r, "unvan", 250);
            maxLen(p, r, "ad", 100);
            maxLen(p, r, "soyad", 100);
            maxLen(p, r, "vergi_dairesi", 100);
            maxLen(p, r, "eposta", 200);
            maxLen(p, r, "telefon", 30);
            if (r.get("eposta") != null && !r.get("eposta").matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
                p.error(r, "eposta", "Geçerli bir e-posta adresi giriniz");
            }
            String currency = currency(p, r, "para_birimi", currencies);
            Integer term = integer(p, r, "vade_gun", 0, 3650);
            BigDecimal risk = decimal(p, r, "risk_limiti");
            if (risk != null && risk.signum() < 0) p.error(r, "risk_limiti", "Risk limiti eksi olamaz");

            if (p.errors.size() == before) {
                boolean corp = type == LegalType.CORPORATE;
                p.items.add(new PartyRow(code, role, type, corp ? r.get("unvan") : null, corp ? null : r.get("ad"),
                        corp ? null : r.get("soyad"), taxId, r.get("vergi_dairesi"), currency, term == null ? 0 : term,
                        risk, r.get("eposta"), r.get("telefon")));
            }
        }
        p.sourceTotal = BigDecimal.valueOf(records.size());
    }

    private void prepareProducts(List<Rec> records, Prepared p, Set<String> currencies) {
        Set<String> existingCodes = new HashSet<>(jdbc.queryForList("select code from product", String.class));
        Set<String> existingBarcodes = new HashSet<>(jdbc.queryForList(
                "select barcode from product where barcode is not null", String.class));
        Set<String> fileBarcodes = new HashSet<>();
        Map<String, Long> units = new HashMap<>();
        jdbc.query("select id, code from unit where is_active", rs -> {
            units.put(CsvValues.key(rs.getString("code")), rs.getLong("id"));
        });
        Map<BigDecimal, Long> vatRates = new HashMap<>();
        jdbc.query("select id, rate from vat_rate where is_active", rs -> {
            vatRates.put(rs.getBigDecimal("rate").stripTrailingZeros(), rs.getLong("id"));
        });
        Set<String> fileCodes = new HashSet<>();
        for (Rec r : records) {
            int before = p.errors.size();
            String code = r.get("kod");
            if (code == null) p.error(r, "kod", "Ürün kodu zorunludur");
            else if (code.length() > 50) p.error(r, "kod", "Ürün kodu en fazla 50 karakter olabilir");
            else if (existingCodes.contains(code)) p.error(r, "kod", "Bu kodla bir ürün zaten var");
            else if (!fileCodes.add(code)) p.error(r, "kod", "Kod dosyada birden fazla kez geçiyor");
            if (r.get("ad") == null) p.error(r, "ad", "Ürün adı zorunludur");
            maxLen(p, r, "ad", 250);
            maxLen(p, r, "barkod", 50);
            String barcode = r.get("barkod");
            if (barcode != null && existingBarcodes.contains(barcode)) p.error(r, "barkod", "Bu barkod başka bir üründe kayıtlı");
            else if (barcode != null && !fileBarcodes.add(barcode)) p.error(r, "barkod", "Barkod dosyada birden fazla kez geçiyor");
            String type = switch (r.get("tur") == null ? "" : CsvValues.key(r.get("tur"))) {
                case "MAL", "GOODS" -> "GOODS";
                case "HIZMET", "SERVICE" -> "SERVICE";
                default -> null;
            };
            if (type == null) p.error(r, "tur", "Tür MAL veya HIZMET olmalıdır");
            Long unitId = r.get("birim") == null ? null : units.get(CsvValues.key(r.get("birim")));
            if (unitId == null) p.error(r, "birim", "Birim tanımlı değil (ör. ADET, KG, LT)");
            BigDecimal rate = decimal(p, r, "kdv_orani");
            Long vatId = rate == null ? null : vatRates.get(rate.stripTrailingZeros());
            if (vatId == null) p.error(r, "kdv_orani", "KDV oranı tanımlı değil (0, 1, 10, 20)");
            BigDecimal purchase = nonNegative(p, r, "alis_fiyati");
            BigDecimal sales = nonNegative(p, r, "satis_fiyati");
            BigDecimal min = nonNegative(p, r, "min_stok");
            String currency = currency(p, r, "para_birimi", currencies);
            Boolean track = bool(p, r, "stok_takibi");
            if ("SERVICE".equals(type) && Boolean.TRUE.equals(track)) {
                p.error(r, "stok_takibi", "Hizmet ürünlerinde stok takibi yapılamaz");
            }
            String expiryKind = r.get("tarih_turu") == null ? null : CsvValues.key(r.get("tarih_turu"));
            if (expiryKind != null && !Set.of("STT", "TETT").contains(expiryKind)) {
                p.error(r, "tarih_turu", "Tarih türü STT veya TETT olmalıdır");
            } else if (expiryKind != null && ("SERVICE".equals(type) || Boolean.FALSE.equals(track))) {
                p.error(r, "tarih_turu", "Tarih takibi yalnızca stok takipli üründe yapılır");
            }
            if (p.errors.size() == before) {
                boolean trackStock = track != null ? track : "GOODS".equals(type);
                p.items.add(new ProductRow(code, r.get("ad"), type, unitId, vatId, barcode, purchase, sales,
                        currency, trackStock, min, expiryKind));
            }
        }
        p.sourceTotal = BigDecimal.valueOf(records.size());
    }

    private void preparePartyOpenings(List<Rec> records, Prepared p, Set<String> currencies) {
        Map<String, Long> parties = new HashMap<>();
        jdbc.query("select id, code from party", rs -> {
            parties.put(rs.getString("code"), rs.getLong("id"));
        });
        Set<Long> withOpening = new HashSet<>(jdbc.queryForList(
                "select distinct party_id from party_transaction where source_type = 'OPENING'", Long.class));
        Set<Long> filePartyIds = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Rec r : records) {
            int before = p.errors.size();
            Long partyId = r.get("cari_kod") == null ? null : parties.get(r.get("cari_kod"));
            if (partyId == null) p.error(r, "cari_kod", "Cari bulunamadı (önce cari kartları aktarın)");
            else if (withOpening.contains(partyId)) p.error(r, "cari_kod", "Bu carinin açılış bakiyesi zaten var");
            else if (!filePartyIds.add(partyId)) p.error(r, "cari_kod", "Cari dosyada birden fazla kez geçiyor");
            LocalDate date = requiredDate(p, r, "tarih");
            LocalDate due = date(p, r, "vade");
            BigDecimal debit = nonNegative(p, r, "borc");
            BigDecimal credit = nonNegative(p, r, "alacak");
            boolean hasDebit = debit != null && debit.signum() > 0;
            boolean hasCredit = credit != null && credit.signum() > 0;
            if (hasDebit == hasCredit) p.error(r, "borc", "Borç veya alacaktan yalnızca biri dolu ve sıfırdan büyük olmalıdır");
            String currency = currency(p, r, "para_birimi", currencies);
            BigDecimal rate = decimal(p, r, "kur");
            if ("TRY".equals(currency)) {
                if (rate != null && rate.compareTo(BigDecimal.ONE) != 0) p.error(r, "kur", "TL bakiyede kur 1 olmalıdır");
                rate = BigDecimal.ONE;
            } else if (rate == null || rate.signum() <= 0) {
                p.error(r, "kur", "Dövizli bakiyede kur zorunludur");
            }
            maxLen(p, r, "aciklama", 500);
            if (p.errors.size() == before) {
                BigDecimal d = hasDebit ? debit.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
                BigDecimal c = hasCredit ? credit.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
                BigDecimal dTry = d.multiply(rate).setScale(2, RoundingMode.HALF_UP);
                BigDecimal cTry = c.multiply(rate).setScale(2, RoundingMode.HALF_UP);
                total = total.add(dTry).subtract(cTry);
                p.items.add(new PartyOpeningRow(partyId, date, due, d, c, currency, rate, dTry, cTry,
                        r.get("aciklama") == null ? "Açılış bakiyesi (veri geçişi)" : r.get("aciklama")));
            }
        }
        p.sourceTotal = total.setScale(2, RoundingMode.HALF_UP);
    }

    private void prepareStockOpenings(List<Rec> records, Prepared p) {
        Map<String, long[]> products = new HashMap<>();
        jdbc.query("select id, code, track_stock, expiry_kind from product", rs -> {
            products.put(rs.getString("code"), new long[]{rs.getLong("id"), rs.getBoolean("track_stock") ? 1 : 0,
                    rs.getString("expiry_kind") == null ? 0 : 1});
        });
        Map<String, Long> warehouses = new HashMap<>();
        jdbc.query("select id, code from warehouse", rs -> {
            warehouses.put(rs.getString("code"), rs.getLong("id"));
        });
        Set<String> withOpening = new HashSet<>(jdbc.queryForList(
                "select distinct m.product_id || '/' || m.warehouse_id || '/' || coalesce(l.lot_no, '') from stock_movement m "
                        + "left join stock_lot l on l.id = m.lot_id where m.movement_type = 'OPENING'",
                String.class));
        Set<String> fileKeys = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Rec r : records) {
            int before = p.errors.size();
            long[] product = r.get("urun_kod") == null ? null : products.get(r.get("urun_kod"));
            if (product == null) p.error(r, "urun_kod", "Ürün bulunamadı (önce ürün kartlarını aktarın)");
            else if (product[1] == 0) p.error(r, "urun_kod", "Ürünün stok takibi yok");
            Long warehouse = r.get("depo_kod") == null ? null : warehouses.get(r.get("depo_kod"));
            if (warehouse == null) p.error(r, "depo_kod", "Depo bulunamadı");
            boolean tracked = product != null && product[2] == 1;
            String lotNo = tracked ? r.get("parti_no") : null;
            LocalDate expiry = tracked ? requiredDate(p, r, "son_tarih") : null;
            if (tracked && lotNo == null) p.error(r, "parti_no", "Ürün partiyle izleniyor, parti numarası zorunludur (BR-30)");
            if (tracked) maxLen(p, r, "parti_no", 50);
            if (product != null && warehouse != null) {
                String key = product[0] + "/" + warehouse + "/" + (lotNo == null ? "" : lotNo);
                if (withOpening.contains(key)) p.error(r, "urun_kod", "Bu ürünün bu depoda açılış stoğu zaten var");
                else if (!fileKeys.add(key)) p.error(r, "urun_kod", "Ürün-depo dosyada birden fazla kez geçiyor");
            }
            LocalDate date = requiredDate(p, r, "tarih");
            BigDecimal qty = decimal(p, r, "miktar");
            if (qty == null || qty.signum() <= 0) p.error(r, "miktar", "Miktar sıfırdan büyük olmalıdır");
            else if (qty.scale() > 4) p.error(r, "miktar", "Miktar en fazla 4 ondalık basamak olabilir");
            BigDecimal cost = nonNegative(p, r, "birim_maliyet");
            if (p.errors.size() == before) {
                total = total.add(qty);
                p.items.add(new StockOpeningRow(product[0], warehouse, date, qty, cost, lotNo, expiry));
            }
        }
        p.sourceTotal = total;
    }

    private void prepareTreasuryOpenings(List<Rec> records, Prepared p) {
        Map<String, Object[]> accounts = new HashMap<>();
        jdbc.query("select id, code, account_type from treasury_account", rs -> {
            accounts.put(rs.getString("code"), new Object[]{rs.getLong("id"), rs.getString("account_type")});
        });
        Set<Long> withOpening = new HashSet<>(jdbc.queryForList(
                "select distinct treasury_account_id from treasury_movement where movement_type = 'OPENING'", Long.class));
        Set<Long> fileIds = new HashSet<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Rec r : records) {
            int before = p.errors.size();
            Object[] account = r.get("hesap_kod") == null ? null : accounts.get(r.get("hesap_kod"));
            Long accountId = account == null ? null : (Long) account[0];
            if (accountId == null) p.error(r, "hesap_kod", "Kasa/banka hesabı bulunamadı");
            else if (withOpening.contains(accountId)) p.error(r, "hesap_kod", "Bu hesabın açılış bakiyesi zaten var");
            else if (!fileIds.add(accountId)) p.error(r, "hesap_kod", "Hesap dosyada birden fazla kez geçiyor");
            LocalDate date = requiredDate(p, r, "tarih");
            BigDecimal amount = decimal(p, r, "tutar");
            if (amount == null || amount.signum() == 0) p.error(r, "tutar", "Tutar sıfırdan farklı olmalıdır");
            else if (amount.signum() < 0 && account != null && "CASH".equals(account[1])) {
                p.error(r, "tutar", "Kasa bakiyesi eksi olamaz");
            }
            maxLen(p, r, "aciklama", 500);
            if (p.errors.size() == before) {
                BigDecimal a = amount.setScale(2, RoundingMode.HALF_UP);
                total = total.add(a);
                p.items.add(new TreasuryOpeningRow(accountId, date, a,
                        r.get("aciklama") == null ? "Açılış bakiyesi (veri geçişi)" : r.get("aciklama")));
            }
        }
        p.sourceTotal = total;
    }

    // ================================================================== yazma

    private void apply(MigrationEntity entity, Prepared p, Long batchId, Long userId) {
        for (Object item : p.items) {
            switch (item) {
                case PartyRow r -> jdbc.update("""
                        insert into party (code, party_role, legal_type, title, first_name, last_name, tax_id, tax_office,
                                           currency_code, payment_term_days, risk_limit, email, phone, created_by,
                                           updated_by, migration_batch_id)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, r.code(), r.role(), r.legalType().name(), r.title(), r.firstName(), r.lastName(), r.taxId(),
                        r.taxOffice(), r.currency(), r.termDays(), r.riskLimit(), r.email(), r.phone(), userId, userId, batchId);
                case ProductRow r -> jdbc.update("""
                        insert into product (code, name, product_type, unit_id, vat_rate_id, barcode, purchase_price,
                                             sales_price, currency_code, track_stock, min_stock, expiry_kind, created_by, updated_by,
                                             migration_batch_id)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, r.code(), r.name(), r.type(), r.unitId(), r.vatRateId(), r.barcode(), r.purchasePrice(),
                        r.salesPrice(), r.currency(), r.trackStock(), r.minStock(), r.expiryKind(), userId, userId, batchId);
                case PartyOpeningRow r -> jdbc.update("""
                        insert into party_transaction (party_id, txn_date, due_date, source_type, description, debit, credit,
                                                       currency_code, exchange_rate, debit_try, credit_try,
                                                       migration_batch_id, created_by)
                        values (?, ?, ?, 'OPENING', ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, r.partyId(), r.date(), r.dueDate(), r.description(), r.debit(), r.credit(), r.currency(),
                        r.rate(), r.debitTry(), r.creditTry(), batchId, userId);
                case StockOpeningRow r -> jdbc.update("""
                        insert into stock_movement (product_id, warehouse_id, movement_date, movement_type, quantity,
                                                    unit_cost, lot_id, description, migration_batch_id, created_by)
                        values (?, ?, ?, 'OPENING', ?, ?, ?, ?, ?, ?)
                        """, r.productId(), r.warehouseId(), r.date(), r.quantity(), r.unitCost(), lotId(r),
                        "Açılış stoğu (veri geçişi #" + batchId + ")", batchId, userId);
                case TreasuryOpeningRow r -> jdbc.update("""
                        insert into treasury_movement (treasury_account_id, movement_date, movement_type, amount_in,
                                                       amount_out, description, migration_batch_id, created_by)
                        values (?, ?, 'OPENING', ?, ?, ?, ?, ?)
                        """, r.accountId(), r.date(), r.amount().signum() > 0 ? r.amount() : BigDecimal.ZERO,
                        r.amount().signum() < 0 ? r.amount().negate() : BigDecimal.ZERO, r.description(), batchId, userId);
                default -> throw new IllegalStateException("Bilinmeyen satır: " + item);
            }
        }
    }

    /** Açılış satırının partisi; aynı parti başka depoda da varsa ortak kayıt kullanılır, tarihi farklıysa aktarım durur. */
    private Long lotId(StockOpeningRow r) {
        if (r.lotNo() == null) {
            return null;
        }
        jdbc.update("insert into stock_lot (product_id, lot_no, expiry_date, expiry_kind) "
                + "select id, ?, ?, expiry_kind from product where id = ? on conflict (product_id, lot_no) do nothing",
                r.lotNo(), r.expiryDate(), r.productId());
        var lot = jdbc.queryForMap("select id, expiry_date from stock_lot where product_id = ? and lot_no = ?",
                r.productId(), r.lotNo());
        if (!r.expiryDate().equals(((java.sql.Date) lot.get("expiry_date")).toLocalDate())) {
            throw new BusinessException(r.lotNo() + " partisi farklı bir tarihle kayıtlı; aynı partinin iki tarihi olamaz");
        }
        return (Long) lot.get("id");
    }

    /** Veritabanına yazılanın kontrol toplamı (mutabakat). */
    BigDecimal targetTotal(MigrationEntity entity, Long batchId) {
        String sql = switch (entity) {
            case PARTY -> "select count(*) from party where migration_batch_id = ?";
            case PRODUCT -> "select count(*) from product where migration_batch_id = ?";
            case PARTY_OPENING -> "select coalesce(sum(debit_try - credit_try), 0) from party_transaction where migration_batch_id = ?";
            case STOCK_OPENING -> "select coalesce(sum(quantity), 0) from stock_movement where migration_batch_id = ?";
            case TREASURY_OPENING -> "select coalesce(sum(amount_in - amount_out), 0) from treasury_movement where migration_batch_id = ?";
        };
        BigDecimal v = jdbc.queryForObject(sql, BigDecimal.class, batchId);
        return v == null ? BigDecimal.ZERO : v;
    }

    private Long saveBatch(MigrationEntity entity, String fileName, String sha, boolean dryRun, String status,
                           int rows, int success, Prepared p, String failure, Long userId) {
        Long id = jdbc.queryForObject("""
                insert into migration_batch (entity, file_name, file_sha256, dry_run, row_count, success_count, error_count,
                                             source_control_total, status, failure_message, finished_at, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, case when ? then now() end, ?) returning id
                """, Long.class, entity.name(), truncate(fileName, 255), sha, dryRun, rows, success, p.errors.size(),
                p.sourceTotal, status, truncate(failure, 500), !"IMPORTED".equals(status), userId);
        List<Object[]> args = p.errors.stream().limit(MAX_STORED_ERRORS)
                .map(e -> new Object[]{id, e.rowNo(), e.field(), truncate(e.message(), 500), p.rawByRow.get(e.rowNo())})
                .toList();
        if (!args.isEmpty()) {
            jdbc.batchUpdate("insert into migration_error (migration_batch_id, row_no, field, message, raw_row) "
                    + "values (?, ?, ?, ?, ?)", args);
        }
        return id;
    }

    // ================================================================== alan yardımcıları

    private static void maxLen(Prepared p, Rec r, String col, int max) {
        String v = r.get(col);
        if (v != null && v.length() > max) p.error(r, col, "En fazla " + max + " karakter olabilir");
    }

    private static BigDecimal decimal(Prepared p, Rec r, String col) {
        try {
            return CsvValues.decimal(r.get(col));
        } catch (IllegalArgumentException e) {
            p.error(r, col, e.getMessage());
            return null;
        }
    }

    private static BigDecimal nonNegative(Prepared p, Rec r, String col) {
        BigDecimal v = decimal(p, r, col);
        if (v != null && v.signum() < 0) {
            p.error(r, col, "Eksi olamaz");
            return null;
        }
        return v;
    }

    private static Integer integer(Prepared p, Rec r, String col, int min, int max) {
        BigDecimal v = decimal(p, r, col);
        if (v == null) return null;
        if (v.stripTrailingZeros().scale() > 0 || v.compareTo(BigDecimal.valueOf(min)) < 0
                || v.compareTo(BigDecimal.valueOf(max)) > 0) {
            p.error(r, col, min + " ile " + max + " arasında tam sayı olmalıdır");
            return null;
        }
        return v.intValue();
    }

    private static Boolean bool(Prepared p, Rec r, String col) {
        try {
            return CsvValues.bool(r.get(col));
        } catch (IllegalArgumentException e) {
            p.error(r, col, e.getMessage());
            return null;
        }
    }

    private static LocalDate date(Prepared p, Rec r, String col) {
        try {
            return CsvValues.date(r.get(col));
        } catch (IllegalArgumentException e) {
            p.error(r, col, e.getMessage());
            return null;
        }
    }

    private static LocalDate requiredDate(Prepared p, Rec r, String col) {
        if (r.get(col) == null) {
            p.error(r, col, "Tarih zorunludur");
            return null;
        }
        return date(p, r, col);
    }

    private static String currency(Prepared p, Rec r, String col, Set<String> currencies) {
        String v = r.get(col) == null ? "TRY" : r.get(col).toUpperCase(java.util.Locale.ROOT);
        if ("TL".equals(v)) v = "TRY";
        if (!currencies.contains(v)) {
            p.error(r, col, "Para birimi tanımlı değil: " + v);
            return null;
        }
        return v;
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null) t = t.getCause();
        return truncate(t.getMessage(), 300);
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
