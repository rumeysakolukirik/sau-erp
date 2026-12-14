package com.sau.erp.user.repository;

import com.sau.erp.user.domain.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByKeycloakId(UUID keycloakId);

    java.util.List<AppUser> findAllByActiveTrueOrderByFullNameAsc();
}
