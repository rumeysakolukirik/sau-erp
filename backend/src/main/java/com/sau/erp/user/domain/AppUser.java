package com.sau.erp.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Keycloak kullanıcısının yerel gölge kaydı. Şifre ve rol burada tutulmaz;
 * denetim kayıtları (created_by vb.) ve görev atamaları bu tabloya bağlanır.
 */
@Entity
@Table(name = "app_user")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "keycloak_id", nullable = false, unique = true)
    private UUID keycloakId;

    @Column(nullable = false, unique = true, length = 100)
    private String username;

    @Column(name = "full_name", nullable = false, length = 200)
    private String fullName;

    @Column(length = 200)
    private String email;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AppUser() {
    }

    public AppUser(UUID keycloakId, String username, String fullName, String email) {
        this.keycloakId = keycloakId;
        this.username = username;
        this.fullName = fullName;
        this.email = email;
        this.createdAt = Instant.now();
    }

    /** Keycloak/LDAP'taki güncel bilgileri yansıtır ve son görülme zamanını günceller. */
    public void syncProfile(String username, String fullName, String email, Instant seenAt) {
        this.username = username;
        this.fullName = fullName;
        this.email = email;
        this.lastLoginAt = seenAt;
    }

    public Long getId() { return id; }
    public UUID getKeycloakId() { return keycloakId; }
    public String getUsername() { return username; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public boolean isActive() { return active; }
    public Instant getLastLoginAt() { return lastLoginAt; }
}
