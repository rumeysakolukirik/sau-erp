package com.sau.erp.stock.service;

import com.sau.erp.common.exception.BusinessException;
import com.sau.erp.common.exception.ErrorCode;
import com.sau.erp.common.security.Roles;
import com.sau.erp.user.domain.AppUser;
import com.sau.erp.user.service.CurrentUserService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Oturumdaki kullanıcının görebildiği depolar (SUB-01). Bölge müdürü yalnızca kendi bölgesinin şubelerini, şubeye atanmış
 * depo çalışanı yalnızca kendi şubesini görür. Diğer roller ve merkez deposu çalışanı sınırsızdır.
 */
@Component
public class BranchScope {

    private final JdbcTemplate jdbc;
    private final CurrentUserService currentUser;

    public BranchScope(JdbcTemplate jdbc, CurrentUserService currentUser) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
    }

    /** Görülebilen depoların kimlikleri; sınır yoksa null. Bölgesi atanmamış bölge müdürü hiçbir şube görmez. */
    public Set<Long> visibleWarehouses() {
        return visibleWarehouses(currentUser::hasRole, currentUser::currentUser);
    }

    /** Oturum dışında (sabah özeti) aynı kural. */
    public Set<Long> visibleWarehouses(Set<String> roles, AppUser user) {
        return visibleWarehouses(roles::contains, () -> Optional.of(user));
    }

    private Set<Long> visibleWarehouses(Predicate<String> hasRole, Supplier<Optional<AppUser>> user) {
        if (hasRole.test(Roles.YONETICI) || hasRole.test(Roles.MUHASEBE) || hasRole.test(Roles.SATIS)) {
            return null;
        }
        if (hasRole.test(Roles.BOLGE_MUDURU)) {
            return new HashSet<>(jdbc.queryForList("select id from warehouse where region_id = ?", Long.class,
                    user.get().map(AppUser::getRegionId).orElse(null)));
        }
        if (hasRole.test(Roles.DEPO)) {
            return user.get().map(AppUser::getWarehouseId).<Set<Long>>map(Set::of).orElse(null);
        }
        return null; // zamanlanmış görev; uç noktalar rolsüz kullanıcıyı zaten içeri almaz
    }

    /** Kullanıcı bir şubeyle veya bölgeyle sınırlı değilse true. */
    public boolean isCentral() {
        return visibleWarehouses() == null;
    }

    public boolean canSee(Long warehouseId) {
        Set<Long> visible = visibleWarehouses();
        return visible == null || visible.contains(warehouseId);
    }

    public void require(Long warehouseId) {
        if (!canSee(warehouseId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Bu depo sizin yetki alanınızda değil");
        }
    }

    /** Depo tanımı ve ürün kartı gibi tüm şirketi etkileyen işler merkezin işidir. */
    public void requireCentral() {
        if (!isCentral()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Bu işlemi yalnızca merkez yapabilir");
        }
    }

    public <T> List<T> filter(List<T> rows, java.util.function.Function<T, Long> warehouseId) {
        Set<Long> visible = visibleWarehouses();
        return visible == null ? rows : rows.stream().filter(r -> visible.contains(warehouseId.apply(r))).toList();
    }
}
