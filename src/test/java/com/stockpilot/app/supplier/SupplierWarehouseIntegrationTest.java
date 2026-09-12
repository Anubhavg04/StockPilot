package com.stockpilot.app.supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockpilot.app.supplier.dto.SupplierRequest;
import com.stockpilot.app.supplier.dto.UpdateSupplierStatusRequest;
import com.stockpilot.app.supplier.entity.Supplier;
import com.stockpilot.app.supplier.entity.SupplierStatus;
import com.stockpilot.app.support.AbstractIntegrationTest;
import com.stockpilot.app.user.entity.Role;
import com.stockpilot.app.warehouse.dto.WarehouseRequest;
import com.stockpilot.app.warehouse.entity.Warehouse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * Supplier and warehouse behaviour: uniqueness of the natural keys, status and
 * active transitions, validation, and list filtering.
 */
class SupplierWarehouseIntegrationTest extends AbstractIntegrationTest {

    private String adminToken;

    @BeforeEach
    void authenticate() {
        adminToken = tokenFor(Role.ADMIN);
    }

    // ---- suppliers ----------------------------------------------------------

    @Test
    @DisplayName("supplier create defaults to ACTIVE and round-trips its contact details")
    void supplierCreateDefaultsToActive() throws Exception {
        mockMvc.perform(post("/api/suppliers")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new SupplierRequest("Bosch Supply", "Rita Ray",
                                "rita@bosch.test", "+1-555-0100", "12 Industrial Way"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Bosch Supply"))
                .andExpect(jsonPath("$.contactPerson").value("Rita Ray"))
                .andExpect(jsonPath("$.email").value("rita@bosch.test"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("duplicate supplier name is rejected case-insensitively")
    void duplicateSupplierName() throws Exception {
        supplierRepository.save(Supplier.builder().name("Acme Parts").status(SupplierStatus.ACTIVE).build());

        mockMvc.perform(post("/api/suppliers")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new SupplierRequest("acme parts", null, null, null, null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));

        assertThat(supplierRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("supplier status can be moved through ACTIVE / SUSPENDED / INACTIVE")
    void supplierStatusTransitions() throws Exception {
        Supplier supplier = createSupplier();

        for (SupplierStatus target : new SupplierStatus[]{
                SupplierStatus.SUSPENDED, SupplierStatus.INACTIVE, SupplierStatus.ACTIVE}) {
            mockMvc.perform(patch("/api/suppliers/%d/status".formatted(supplier.getId()))
                            .header("Authorization", bearer(adminToken))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new UpdateSupplierStatusRequest(target))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value(target.name()));

            assertThat(supplierRepository.findById(supplier.getId()).orElseThrow().getStatus())
                    .isEqualTo(target);
        }
    }

    @Test
    @DisplayName("supplier update rejects a name already taken by another supplier")
    void supplierUpdateNameClash() throws Exception {
        Supplier first = createSupplier();
        Supplier second = createSupplier();

        mockMvc.perform(put("/api/suppliers/" + second.getId())
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new SupplierRequest(first.getName(), null, null, null, null))))
                .andExpect(status().isConflict());

        mockMvc.perform(put("/api/suppliers/" + second.getId())
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new SupplierRequest(second.getName(), "New Contact", null, null, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contactPerson").value("New Contact"));
    }

    @Test
    @DisplayName("supplier payload validation: blank name and malformed email are rejected")
    void supplierValidation() throws Exception {
        mockMvc.perform(post("/api/suppliers")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new SupplierRequest("", null, "not-an-email", null, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(supplierRepository.count()).isZero();
    }

    @Test
    @DisplayName("unknown supplier id returns 404")
    void unknownSupplier() throws Exception {
        mockMvc.perform(get("/api/suppliers/778899").header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("supplier list filters by status and searches by name")
    void supplierListFilters() throws Exception {
        Supplier active = supplierRepository.save(
                Supplier.builder().name("Northwind Traders").status(SupplierStatus.ACTIVE).build());
        supplierRepository.save(
                Supplier.builder().name("Southgate Metals").status(SupplierStatus.SUSPENDED).build());

        mockMvc.perform(get("/api/suppliers").param("status", "ACTIVE")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(active.getId()));

        mockMvc.perform(get("/api/suppliers").param("search", "metals")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Southgate Metals"));

        mockMvc.perform(get("/api/suppliers").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    // ---- warehouses ---------------------------------------------------------

    @Test
    @DisplayName("warehouse create/update/disable round-trip")
    void warehouseLifecycle() throws Exception {
        String created = mockMvc.perform(post("/api/warehouses")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new WarehouseRequest("  MAIN-1  ", "  Main Depot  ",
                                "1 Dock Road", "Bristol", "UK"))))
                .andExpect(status().isCreated())
                // Code and name are trimmed on the way in.
                .andExpect(jsonPath("$.code").value("MAIN-1"))
                .andExpect(jsonPath("$.name").value("Main Depot"))
                .andExpect(jsonPath("$.city").value("Bristol"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(created).get("id").asLong();

        mockMvc.perform(put("/api/warehouses/" + id)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new WarehouseRequest("MAIN-1", "Main Distribution Centre",
                                "2 Dock Road", "Bath", "UK"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Main Distribution Centre"))
                .andExpect(jsonPath("$.city").value("Bath"));

        mockMvc.perform(delete("/api/warehouses/" + id).header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        assertThat(warehouseRepository.findById(id).orElseThrow().isActive()).isFalse();
    }

    @Test
    @DisplayName("duplicate warehouse code is rejected case-insensitively")
    void duplicateWarehouseCode() throws Exception {
        Warehouse existing = createWarehouse();

        mockMvc.perform(post("/api/warehouses")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new WarehouseRequest(existing.getCode().toLowerCase(),
                                "Clone", null, null, null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));

        assertThat(warehouseRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("warehouse payload validation: blank code and name are rejected")
    void warehouseValidation() throws Exception {
        mockMvc.perform(post("/api/warehouses")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new WarehouseRequest("", "", null, null, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(warehouseRepository.count()).isZero();
    }

    @Test
    @DisplayName("warehouse list filters by active flag and searches over code and name")
    void warehouseListFilters() throws Exception {
        Warehouse open = createWarehouse(true);
        Warehouse closed = createWarehouse(false);

        mockMvc.perform(get("/api/warehouses").param("active", "true")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(open.getId()));

        mockMvc.perform(get("/api/warehouses").param("search", closed.getCode().toLowerCase())
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(closed.getId()));

        mockMvc.perform(get("/api/warehouses").param("search", "Warehouse")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }
}
