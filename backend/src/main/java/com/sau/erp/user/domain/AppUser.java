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

    /** Bildirimlerin gideceği adres; boşsa Keycloak'taki e-posta kullanılır. */
    @Column(name = "notification_email", length = 200)
    private String notificationEmail;

    @Column(name = "notify_approvals", nullable = false)
    private boolean notifyApprovals = true;

    @Column(name = "notify_daily_summary", nullable = false)
    private boolean notifyDailySummary = true;

    /** Son girişteki roller (virgüllü). Yalnızca bildirim alıcısını bulmak içindir, yetki kontrolünde kullanılmaz. */
    @Column(name = "last_roles", length = 100)
    private String lastRoles;

    /** Bölge müdürünün bölgesi; yalnızca o bölgenin şubelerini görür (SUB-01). */
    @Column(name = "region_id")
    private Long regionId;

    /** Şube çalışanının şubesi; boşsa merkez çalışanıdır. */
    @Column(name = "warehouse_id")
    private Long warehouseId;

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
    public void syncProfile(String username, String fullName, String email, String roles, Instant seenAt) {
        this.username = username;
        this.fullName = fullName;
        this.email = email;
        this.lastRoles = roles;
        this.lastLoginAt = seenAt;
    }

    /** Kimlik sunucusu yeniden kurulunca aynı kullanıcı yeni bir kimlik numarası alır; kayıt o numaraya bağlanır. */
    public void relink(UUID keycloakId) {
        this.keycloakId = keycloakId;
    }

    public void applyNotificationSettings(String notificationEmail, boolean approvals, boolean dailySummary) {
        this.notificationEmail = notificationEmail;
        this.notifyApprovals = approvals;
        this.notifyDailySummary = dailySummary;
    }

    public void assignScope(Long regionId, Long warehouseId) {
        this.regionId = regionId;
        this.warehouseId = warehouseId;
    }

    public Long getRegionId() { return regionId; }
    public Long getWarehouseId() { return warehouseId; }
    public Long getId() { return id; }
    public UUID getKeycloakId() { return keycloakId; }
    public String getUsername() { return username; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public String getNotificationEmail() { return notificationEmail; }
    public boolean isNotifyApprovals() { return notifyApprovals; }
    public boolean isNotifyDailySummary() { return notifyDailySummary; }
    public String getLastRoles() { return lastRoles; }
    public boolean isActive() { return active; }
    public Instant getLastLoginAt() { return lastLoginAt; }
}
