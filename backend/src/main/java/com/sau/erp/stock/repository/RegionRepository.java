package com.sau.erp.stock.repository;

import com.sau.erp.stock.domain.Region;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RegionRepository extends JpaRepository<Region, Long> {

    List<Region> findAllByOrderByCodeAsc();

    boolean existsByCode(String code);
}
