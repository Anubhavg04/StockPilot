package com.stockpilot.app.supplier.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Create/update payload for a supplier. Status is managed via a dedicated endpoint. */
public record SupplierRequest(
        @NotBlank @Size(max = 150) String name,
        @Size(max = 120) String contactPerson,
        @Email @Size(max = 180) String email,
        @Size(max = 40) String phone,
        @Size(max = 400) String address) {
}
