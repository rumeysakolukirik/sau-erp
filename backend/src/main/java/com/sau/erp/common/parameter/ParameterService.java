package com.sau.erp.common.parameter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/** app_parameter tablosundaki sistem parametrelerini okur (ör. stock.allowNegative). */
@Service
public class ParameterService {

    public static final String STOCK_ALLOW_NEGATIVE = "stock.allowNegative";

    private final JdbcTemplate jdbc;

    public ParameterService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String get(String key, String defaultValue) {
        List<String> values = jdbc.queryForList("select value from app_parameter where key = ?", String.class, key);
        return values.isEmpty() ? defaultValue : values.get(0);
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        return Boolean.parseBoolean(get(key, String.valueOf(defaultValue)));
    }

    public BigDecimal getDecimal(String key, BigDecimal defaultValue) {
        String v = get(key, null);
        return v == null ? defaultValue : new BigDecimal(v);
    }
}
