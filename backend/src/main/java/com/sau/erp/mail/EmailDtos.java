package com.sau.erp.mail;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class EmailDtos {

    private EmailDtos() {
    }

    public record EmailSummaryDto(Long id, EmailKind kind, EmailStatus status, String recipient, String subject,
                                  String attachmentName, Long partyId, String partyName, Long invoiceId, int attempts,
                                  String lastError, Instant createdAt, Instant sentAt) {
    }

    public record EmailDetailDto(EmailSummaryDto email, String body) {
    }

    /** Fatura veya ekstre gönderimi. */
    public record SendRequest(@NotBlank @Email @Size(max = 200) String to, @Size(max = 1000) String note) {
    }

    /** Hatırlatma taslağının düzenlenmesi. */
    public record DraftRequest(@NotBlank @Email @Size(max = 200) String to, @NotBlank @Size(max = 250) String subject,
                               @NotBlank @Size(max = 5000) String body) {
    }

    /** email: kullanıcının kendi yazdığı adres; effectiveEmail: bildirimin gideceği adres (yoksa null). */
    public record NotificationSettingsDto(String email, String effectiveEmail, boolean approvals, boolean dailySummary) {
    }

    public record NotificationSettingsRequest(@Email @Size(max = 200) String email, boolean approvals,
                                              boolean dailySummary) {
    }

    public record QueuedDto(boolean queued, String message) {
    }

    public record PreparedDto(int created) {
    }
}
