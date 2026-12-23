package com.sau.erp.desk;

import com.sau.erp.common.api.ApiResponse;
import com.sau.erp.common.security.Roles;
import com.sau.erp.stock.service.BranchScope;
import com.sau.erp.user.service.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/work-items")
@Tag(name = "Bugün Masası", description = "Role göre sıralı iş listesi")
public class WorkItemController {

    private final WorkItemService service;
    private final CurrentUserService currentUser;
    private final BranchScope scope;

    public WorkItemController(WorkItemService service, CurrentUserService currentUser, BranchScope scope) {
        this.service = service;
        this.currentUser = currentUser;
        this.scope = scope;
    }

    @GetMapping
    @PreAuthorize(Roles.STOCK_READERS)
    @Operation(summary = "Bugün beni bekleyen işler (sıra: yasal süre, TL etkisi, bekleme süresi)")
    public ApiResponse<List<WorkItem>> list() {
        var roles = Roles.APP_ROLES.stream().filter(currentUser::hasRole).collect(Collectors.toSet());
        return ApiResponse.ok(service.forUser(roles, scope.visibleWarehouses(), LocalDate.now(ZoneId.of("Europe/Istanbul"))));
    }
}
