package com.sau.erp.common.parameter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Sistem parametrelerini okur (ör. stock.allowNegative). Değerler geçerlilik tarihiyle tutulur (PRM-02);
 * tarih verilmezse bugünkü değer, verilirse o gün geçerli olan değer döner (BR-23).
 */
@Service
public class ParameterService {

    public static final String STOCK_ALLOW_NEGATIVE = "stock.allowNegative";
    public static final String COMMERCIAL_RESPONSE_DAYS = "inbox.commercialResponseDays";
    public static final String DUE_SOON_DAYS = "inbox.dueSoonDays";
    public static final String E_ARCHIVE_CANCEL_DAYS = "invoice.eArchiveCancelDays";
    public static final String SELF_APPROVAL_LIMIT = "invoice.selfApprovalLimitTry";
    public static final String DELIVERY_WARN_HOURS = "invoice.deliveryWarnHours";
    public static final String MAX_DAYS_AFTER_DESPATCH = "invoice.maxDaysAfterDespatch";
    public static final String UNINVOICED_DESPATCH_DAYS = "desk.uninvoicedDespatchDays";
    public static final String REMINDER_DUE_DAYS = "reminder.dueDays";
    public static final String EXPIRY_WARN_DAYS = "expiry.warnDays";
    public static final String TRANSFER_SALES_DAYS = "transfer.salesDays";
    public static final String TRANSFER_TRANSIT_DAYS = "transfer.transitDays";
    public static final String TRANSFER_TRANSPORT_COST = "transfer.transportCostTry";
    public static final String TRANSFER_APPROVAL_HOURS = "transfer.approvalHours";
    public static final String RADAR_PRICE_RISE = "radar.priceRisePercent";
    public static final String RADAR_MONTHLY_INCREASE = "radar.monthlyPriceIncreasePercent";
    public static final String RADAR_MIN_PRICE_IMPACT = "radar.minPriceImpactTry";
    public static final String RADAR_IDLE_DAYS = "radar.idleReceivableDays";
    public static final String RADAR_DEAD_STOCK_DAYS = "radar.deadStockDays";
    public static final String RADAR_DEADLINE_DAYS = "radar.deadlineDays";
    public static final String RADAR_DUPLICATE_DAYS = "radar.duplicateDays";
    public static final String RADAR_RESOLVE_DAYS = "radar.resolveDays";
    public static final String RADAR_SECOND_PERSON_LIMIT = "radar.falseAlarmSecondPersonTry";

    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");

    private final JdbcTemplate jdbc;

    public ParameterService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String get(String key, String defaultValue) {
        return get(key, defaultValue, LocalDate.now(TR));
    }

    /** Parametrenin verilen gündeki değeri. */
    public String get(String key, String defaultValue, LocalDate asOf) {
        List<String> values = jdbc.queryForList("""
                select value from app_parameter_history where parameter_key = ? and valid_from <= ?
                order by valid_from desc, id desc limit 1
                """, String.class, key, asOf);
        return values.isEmpty() ? defaultValue : values.get(0);
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        return Boolean.parseBoolean(get(key, String.valueOf(defaultValue)));
    }

    public BigDecimal getDecimal(String key, BigDecimal defaultValue) {
        String v = get(key, null);
        return v == null ? defaultValue : new BigDecimal(v);
    }

    public int getInt(String key, int defaultValue) {
        return Integer.parseInt(get(key, String.valueOf(defaultValue)));
    }
}
