package com.sau.erp.stock.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.exception.NotFoundException;
import com.sau.erp.common.exception.ValidationFailedException;
import com.sau.erp.stock.repository.RegionRepository;
import com.sau.erp.user.domain.AppUser;
import com.sau.erp.user.repository.AppUserRepository;
import com.sau.erp.user.service.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Kimin hangi bölgeyi veya şubeyi gördüğünü yönetir (SUB-01). Rol Keycloak'tan, alan buradan gelir. */
@Service
public class UserScopeService {

    public record UserScope(Long userId, String username, String fullName, List<String> roles, Long regionId,
                            Long warehouseId) {
    }

    private final AppUserRepository users;
    private final RegionRepository regions;
    private final WarehouseService warehouses;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public UserScopeService(AppUserRepository users, RegionRepository regions, WarehouseService warehouses,
                            CurrentUserService currentUser, AuditService audit) {
        this.users = users;
        this.regions = regions;
        this.warehouses = warehouses;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<UserScope> list() {
        return users.findAllByActiveTrueOrderByFullNameAsc().stream()
                .map(u -> new UserScope(u.getId(), u.getUsername(), u.getFullName(),
                        u.getLastRoles() == null || u.getLastRoles().isBlank() ? List.of() : List.of(u.getLastRoles().split(",")),
                        u.getRegionId(), u.getWarehouseId()))
                .filter(u -> u.roles().contains("DEPO") || u.roles().contains("BOLGE_MUDURU")).toList();
    }

    @Transactional
    public void assign(Long userId, Long regionId, Long warehouseId) {
        AppUser user = users.findById(userId).orElseThrow(() -> new NotFoundException("Kullanıcı", userId));
        if (regionId != null && !regions.existsById(regionId)) {
            throw ValidationFailedException.of("regionId", "Tanımlı olmayan bölge");
        }
        if (warehouseId != null && !warehouses.find(warehouseId).isBranch()) {
            throw ValidationFailedException.of("warehouseId", "Kullanıcı yalnızca bir şubeye atanabilir");
        }
        Map<String, Object> before = scope(user);
        user.assignScope(regionId, warehouseId);
        audit.record("APP_USER", userId, "SCOPE", before, scope(user), currentUser.currentUserId());
    }

    private static Map<String, Object> scope(AppUser u) {
        Map<String, Object> m = new HashMap<>();
        m.put("regionId", u.getRegionId());
        m.put("warehouseId", u.getWarehouseId());
        return m;
    }
}
