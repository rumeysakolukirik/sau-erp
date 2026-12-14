package com.sau.erp.migration;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** Veri geçişi API'sinin yanıtları. */
public final class MigrationDtos {

    private MigrationDtos() {
    }

    public record RowError(int rowNo, String field, String message) {
    }

    /**
     * Bir aktarım paketinin sonucu. dryRun=true ise veritabanına hiçbir şey yazılmamıştır (yalnız doğrulama).
     * sourceControlTotal dosyadan, targetControlTotal veritabanından hesaplanır; aktarımda ikisi eşit olmalıdır.
     */
    public record BatchDto(Long id, MigrationEntity entity, String entityLabel, String fileName, String fileSha256,
                           boolean dryRun, String status, int rowCount, int successCount, int errorCount,
                           String controlTotalName, BigDecimal sourceControlTotal, BigDecimal targetControlTotal,
                           String failureMessage, OffsetDateTime startedAt, OffsetDateTime finishedAt,
                           OffsetDateTime rolledBackAt, List<RowError> errors) {
    }

    public record EntityInfo(MigrationEntity entity, String label, List<String> columns, List<String> required,
                             String controlTotal) {
    }
}
