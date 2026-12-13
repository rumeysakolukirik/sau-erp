package com.sau.erp.definition.repository;

import com.sau.erp.definition.domain.UnitOfMeasure;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UnitOfMeasureRepository extends JpaRepository<UnitOfMeasure, Long> {

    List<UnitOfMeasure> findAllByOrderByCodeAsc();
}
