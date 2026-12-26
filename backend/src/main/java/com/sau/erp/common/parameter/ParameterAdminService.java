package com.sau.erp.common.parameter;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.common.parameter.ParameterDtos.HistoryDto;
import com.sau.erp.common.parameter.ParameterDtos.ParameterDto;
import com.sau.erp.common.parameter.ParameterDtos.UpdateRequest;
import com.sau.erp.user.service.CurrentUserService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/** Parametre Merkezi: listeleme, geçerlilik tarihli değişiklik ve tarihçe (PRM-01, PRM-02). */
@Service
@Transactional(readOnly = true)
public class ParameterAdminService {

    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");

    private final JdbcTemplate jdbc;
    private final ParameterService parameters;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public ParameterAdminService(JdbcTemplate jdbc, ParameterService parameters, CurrentUserService currentUser,
                                 AuditService audit) {
        this.jdbc = jdbc;
        this.parameters = parameters;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    /** Tüm parametreler; asOf verilirse o gün geçerli olan değerlerle. */
    public List<ParameterDto> list(LocalDate asOf) {
        LocalDate day = asOf != null ? asOf : LocalDate.now(TR);
        return query("", day);
    }

    public List<HistoryDto> history(String key) {
        find(key);
        return jdbc.query("""
                select h.id, h.value, h.valid_from, h.note, h.changed_at, u.full_name
                from app_parameter_history h left join app_user u on u.id = h.changed_by
                where h.parameter_key = ? order by h.valid_from desc, h.id desc
                """, (rs, n) -> new HistoryDto(rs.getLong("id"), rs.getString("value"),
                rs.getObject("valid_from", LocalDate.class), rs.getString("note"),
                rs.getTimestamp("changed_at").toInstant(), rs.getString("full_name")), key);
    }

    @Transactional
    public ParameterDto update(String key, UpdateRequest req) {
        ParameterDto p = find(key);
        LocalDate today = LocalDate.now(TR);
        LocalDate from = req.validFrom() != null ? req.validFrom() : today;
        if (from.isBefore(today)) {
            throw ValidationFailedException.of("validFrom",
                    "Geçerlilik tarihi geçmişte olamaz; geçmiş belgeler etkilenmez (BR-23)");
        }
        String value;
        try {
            value = ParameterValueValidator.normalize(p.valueType(), req.value(), p.minValue(), p.maxValue(), p.choices());
        } catch (IllegalArgumentException e) {
            throw ValidationFailedException.of("value", e.getMessage());
        }
        String before = parameters.get(key, null, from);
        if (value.equals(before)) {
            return p;
        }
        Long userId = currentUser.currentUserId();
        Long historyId = jdbc.queryForObject("""
                insert into app_parameter_history (parameter_key, value, valid_from, note, changed_by)
                values (?, ?, ?, ?, ?) returning id
                """, Long.class, key, value, from, req.note() == null || req.note().isBlank() ? null : req.note().trim(), userId);
        audit.record("PARAMETER", historyId, "UPDATE", Map.of("key", key, "value", before == null ? "" : before),
                Map.of("key", key, "value", value, "validFrom", from.toString()), userId);
        return find(key);
    }

    private ParameterDto find(String key) {
        return query("where p.key = ?", LocalDate.now(TR), key).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Parametre", key));
    }

    private List<ParameterDto> query(String where, LocalDate day, Object... args) {
        Object[] all = new Object[args.length + 2];
        all[0] = day;
        all[1] = day;
        System.arraycopy(args, 0, all, 2, args.length);
        return jdbc.query("""
                select p.*, cur.value as current_value, nxt.value as next_value, nxt.valid_from as next_from
                from app_parameter p
                left join lateral (select value from app_parameter_history h
                                   where h.parameter_key = p.key and h.valid_from <= ?
                                   order by h.valid_from desc, h.id desc limit 1) cur on true
                left join lateral (select value, valid_from from app_parameter_history h
                                   where h.parameter_key = p.key and h.valid_from > ?
                                   order by h.valid_from, h.id desc limit 1) nxt on true
                """ + where + " order by p.sort_no, p.key", (rs, n) -> new ParameterDto(rs.getString("key"),
                rs.getString("group_name"), rs.getString("label"), rs.getString("description"),
                rs.getString("value_type"), rs.getBigDecimal("min_value"), rs.getBigDecimal("max_value"),
                rs.getString("choices") == null ? List.of() : List.of(rs.getString("choices").split(",")),
                rs.getString("current_value"), rs.getString("next_value"), rs.getObject("next_from", LocalDate.class)), all);
    }
}
