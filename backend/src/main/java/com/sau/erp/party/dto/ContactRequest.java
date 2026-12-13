package com.sau.erp.party.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ContactRequest(
        @NotBlank @Size(max = 150) String fullName,
        @Size(max = 100) String jobTitle,
        @Size(max = 30) String phone,
        @Email @Size(max = 200) String email) {
}
