package com.sau.erp.finance.repository;

import com.sau.erp.finance.domain.ChequeMovement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChequeMovementRepository extends JpaRepository<ChequeMovement, Long> {

    List<ChequeMovement> findByChequeIdOrderByIdAsc(Long chequeId);
}
