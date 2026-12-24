package com.sau.erp.transfer.service;

import com.sau.erp.audit.AuditService;
import com.sau.erp.common.parameter.ParameterService;
import com.sau.erp.cost.CostLedger;
import com.sau.erp.cost.CostService;
import com.sau.erp.mail.NotificationService;
import com.sau.erp.transfer.domain.BranchTransfer;
import com.sau.erp.transfer.domain.TransferCalculation;
import com.sau.erp.transfer.domain.TransferOrigin;
import com.sau.erp.transfer.domain.TransferStatus;
import com.sau.erp.transfer.repository.BranchTransferRepository;
import com.sau.erp.transfer.service.ExpiryForecastService.ProductShelves;
import com.sau.erp.transfer.service.TransferPlanner.Proposal;
import com.sau.erp.transfer.service.TransferPlanner.Route;
import com.sau.erp.transfer.workflow.TransferWorkflow;
import com.sau.erp.transfer.workflow.TransferWorkflow.Decision;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Transfer önerilerini hesaba göre açar, günceller ve geçersizleşeni geri çeker (TRF-01). Aynı veriyle ikinci
 * çalıştırma hiçbir şeyi değiştirmez. Öneri stoğa dokunmaz; stok, onaydan sonra sevk ve teslimle değişir.
 */
@Service
@Transactional
public class TransferProposalService {

    private static final Logger log = LogManager.getLogger(TransferProposalService.class);
    private static final long LOCK = 7_310_017L;

    private final BranchTransferRepository repository;
    private final ExpiryForecastService forecasts;
    private final CostService costs;
    private final TransferWorkflow workflow;
    private final ParameterService parameters;
    private final NotificationService notifications;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public TransferProposalService(BranchTransferRepository repository, ExpiryForecastService forecasts, CostService costs,
                                   TransferWorkflow workflow, ParameterService parameters,
                                   NotificationService notifications, AuditService audit, JdbcTemplate jdbc) {
        this.repository = repository;
        this.forecasts = forecasts;
        this.costs = costs;
        this.workflow = workflow;
        this.parameters = parameters;
        this.notifications = notifications;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    /** @return yeni açılan öneri sayısı */
    public int refresh(LocalDate today) {
        jdbc.query("select pg_advisory_xact_lock(?)", rs -> { }, LOCK);
        CostLedger ledger = costs.ledger();
        BigDecimal transportCost = parameters.getDecimal(ParameterService.TRANSFER_TRANSPORT_COST, new BigDecimal("500"));
        TransferPlanner planner = forecasts.planner(today);

        Map<Route, BranchTransfer> waiting = new HashMap<>();
        repository.findByOriginAndStatusIn(TransferOrigin.PROPOSAL, List.of(TransferStatus.PROPOSED))
                .forEach(t -> waiting.put(route(t), t));
        // Reddedilen öneri aynı parti ve aynı iki şube için bir daha açılmaz
        Set<Route> rejected = new HashSet<>();
        repository.findByOriginAndStatusIn(TransferOrigin.PROPOSAL, List.of(TransferStatus.REJECTED))
                .forEach(t -> rejected.add(route(t)));

        int opened = 0;
        for (ProductShelves p : forecasts.snapshot(today, ledger)) {
            if (p.unitCost() == null || p.unitCost().signum() <= 0) {
                continue; // maliyeti bilinmeyen malda taşımanın değip değmeyeceği hesaplanamaz
            }
            BigDecimal minQuantity = transportCost.divide(p.unitCost(), 4, RoundingMode.CEILING);
            for (Proposal plan : planner.plan(p.shelves(), p.warnDays(), minQuantity, rejected)) {
                Route route = new Route(plan.lotId(), plan.fromWarehouseId(), plan.toWarehouseId());
                TransferCalculation calculation = calculation(plan, p.unitCost(), transportCost);
                BranchTransfer existing = waiting.remove(route);
                if (existing != null) {
                    existing.recalculate(plan.quantity(), calculation);
                } else {
                    open(p, plan, calculation);
                    opened++;
                }
            }
        }
        for (BranchTransfer t : waiting.values()) {
            t.cancel("Yeni satışlarla hesap değişti, transfere gerek kalmadı", null);
            workflow.complete(t, t.getEscalatedAt() == null ? TransferWorkflow.REGION_APPROVAL
                    : TransferWorkflow.MANAGER_APPROVAL, Decision.IPTAL, false);
            audit.record("BRANCH_TRANSFER", t.getId(), "WITHDRAW", null, Map.of("status", "CANCELLED"), null);
        }
        log.info("Transfer önerileri: {} yeni, {} geri çekildi", opened, waiting.size());
        return opened;
    }

    private void open(ProductShelves p, Proposal plan, TransferCalculation calculation) {
        BranchTransfer t = BranchTransfer.proposal(plan.fromWarehouseId(), plan.toWarehouseId(), calculation, null);
        t.addLine(p.productId(), plan.lotId(), plan.quantity());
        repository.saveAndFlush(t);
        workflow.start(t, true);
        audit.record("BRANCH_TRANSFER", t.getId(), "PROPOSE", null, Map.of("product", p.code(), "quantity", plan.quantity(),
                "savedTry", calculation.savedTry()), null);
        notifications.transferProposed(t.getId(), plan.fromWarehouseId(), text(p, plan), calculation.savedTry(), false);
    }

    private static Route route(BranchTransfer t) {
        return new Route(t.getLines().get(0).getLotId(), t.getFromWarehouseId(), t.getToWarehouseId());
    }

    private String text(ProductShelves p, Proposal plan) {
        Map<Long, String> names = forecasts.branchNames();
        return names.get(plan.fromWarehouseId()) + " şubesinden " + names.get(plan.toWarehouseId()) + " şubesine "
                + plan.quantity().toPlainString() + " " + p.unit() + " " + p.name();
    }

    private static TransferCalculation calculation(Proposal p, BigDecimal unitCost, BigDecimal transportCost) {
        BigDecimal cost = unitCost.setScale(4, RoundingMode.HALF_UP);
        return new TransferCalculation((int) p.daysLeft(), p.fromStock(), p.fromSales(), p.toStock(), p.toSales(),
                p.wasteBefore(), p.wasteAfter(), cost, transportCost,
                p.quantity().multiply(cost).setScale(2, RoundingMode.HALF_UP));
    }

    /** Süresi içinde yanıtlanmayan öneriler yöneticiye geçer (AKS-02). */
    public int escalateOverdue(Instant now) {
        int hours = parameters.getInt(ParameterService.TRANSFER_APPROVAL_HOURS, 24);
        int count = 0;
        for (Long id : repository.findOverdue(now.minus(Duration.ofHours(hours)))) {
            BranchTransfer t = repository.findByIdForUpdate(id).orElseThrow();
            if (t.getStatus() != TransferStatus.PROPOSED || t.getEscalatedAt() != null) {
                continue; // bu sırada karar verilmiş
            }
            workflow.complete(t, TransferWorkflow.REGION_APPROVAL, Decision.SURE_DOLDU, false);
            t.escalate();
            audit.record("BRANCH_TRANSFER", id, "ESCALATE", null, Map.of("hours", hours), null);
            Map<Long, String> names = forecasts.branchNames();
            notifications.transferProposed(id, t.getFromWarehouseId(), names.get(t.getFromWarehouseId()) + " şubesinden "
                    + names.get(t.getToWarehouseId()) + " şubesine transfer önerisi", t.getCalculation().savedTry(), true);
            count++;
        }
        return count;
    }
}
