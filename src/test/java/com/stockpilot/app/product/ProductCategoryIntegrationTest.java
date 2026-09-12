package com.stockpilot.app.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockpilot.app.product.dto.CategoryRequest;
import com.stockpilot.app.product.dto.CreateProductRequest;
import com.stockpilot.app.product.dto.UpdateProductRequest;
import com.stockpilot.app.product.entity.Category;
import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.supplier.entity.Supplier;
import com.stockpilot.app.support.AbstractIntegrationTest;
import com.stockpilot.app.user.entity.Role;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * Product and category CRUD over HTTP: uniqueness, validation, referential
 * checks, PATCH-vs-PUT semantics, soft delete, and list filtering.
 */
class ProductCategoryIntegrationTest extends AbstractIntegrationTest {

    private String adminToken;

    @BeforeEach
    void authenticate() {
        adminToken = tokenFor(Role.ADMIN);
    }

    private CreateProductRequest createRequest(String sku, Long categoryId, Long supplierId) {
        return new CreateProductRequest(sku, "Cordless Drill", "18V, 2 batteries",
                new BigDecimal("129.99"), 10, categoryId, supplierId);
    }

    // ---- categories ---------------------------------------------------------

    @Test
    @DisplayName("category create/read/update/disable round-trip")
    void categoryLifecycle() throws Exception {
        String created = mockMvc.perform(post("/api/categories")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CategoryRequest("  Power Tools  ", "Drills and saws"))))
                .andExpect(status().isCreated())
                // The service trims the incoming name.
                .andExpect(jsonPath("$.name").value("Power Tools"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(created).get("id").asLong();

        mockMvc.perform(get("/api/categories/" + id).header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Power Tools"));

        mockMvc.perform(put("/api/categories/" + id)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CategoryRequest("Hand Tools", "Hammers"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Hand Tools"))
                .andExpect(jsonPath("$.description").value("Hammers"));

        mockMvc.perform(delete("/api/categories/" + id).header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        // Soft delete: the row survives so historical products keep their link.
        assertThat(categoryRepository.findById(id)).isPresent();
    }

    @Test
    @DisplayName("duplicate category names are rejected case-insensitively")
    void duplicateCategoryName() throws Exception {
        createCategory("Fasteners");

        mockMvc.perform(post("/api/categories")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CategoryRequest("fasteners", null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));

        assertThat(categoryRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("unknown category id returns 404 RESOURCE_NOT_FOUND")
    void unknownCategory() throws Exception {
        mockMvc.perform(get("/api/categories/424242").header("Authorization", bearer(adminToken)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("blank category name returns 400 with a field error")
    void categoryValidation() throws Exception {
        mockMvc.perform(post("/api/categories")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CategoryRequest("   ", null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    @DisplayName("categories can be filtered by active flag")
    void categoryActiveFilter() throws Exception {
        Category live = createCategory("Live");
        Category retired = createCategory("Retired");
        mockMvc.perform(delete("/api/categories/" + retired.getId())
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/categories").param("active", "true")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(live.getId()));

        mockMvc.perform(get("/api/categories").param("active", "false")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(retired.getId()));
    }

    // ---- products -----------------------------------------------------------

    @Test
    @DisplayName("product create returns the denormalised category and supplier names")
    void productCreateEmbedsRelatedNames() throws Exception {
        Category category = createCategory("Drills");
        Supplier supplier = createSupplier();

        mockMvc.perform(post("/api/products")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createRequest("DRL-001", category.getId(), supplier.getId()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("DRL-001"))
                .andExpect(jsonPath("$.unitPrice").value(129.99))
                .andExpect(jsonPath("$.reorderLevel").value(10))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.categoryId").value(category.getId()))
                .andExpect(jsonPath("$.categoryName").value("Drills"))
                .andExpect(jsonPath("$.supplierId").value(supplier.getId()))
                .andExpect(jsonPath("$.supplierName").value(supplier.getName()));
    }

    @Test
    @DisplayName("supplier is optional on a product")
    void productWithoutSupplier() throws Exception {
        Category category = createCategory();

        mockMvc.perform(post("/api/products")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createRequest("NO-SUP-1", category.getId(), null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.supplierId").doesNotExist())
                .andExpect(jsonPath("$.supplierName").doesNotExist());
    }

    @Test
    @DisplayName("duplicate SKU is rejected case-insensitively")
    void duplicateSku() throws Exception {
        Category category = createCategory();
        mockMvc.perform(post("/api/products")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createRequest("DUP-1", category.getId(), null))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/products")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createRequest("dup-1", category.getId(), null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));

        assertThat(productRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("creating a product against an unknown category or supplier returns 404")
    void productReferentialChecks() throws Exception {
        Category category = createCategory();

        mockMvc.perform(post("/api/products")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createRequest("REF-1", 987654L, null))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        mockMvc.perform(post("/api/products")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createRequest("REF-2", category.getId(), 987654L))))
                .andExpect(status().isNotFound());

        assertThat(productRepository.count()).isZero();
    }

    @Test
    @DisplayName("invalid product payload reports every offending field")
    void productValidation() throws Exception {
        mockMvc.perform(post("/api/products")
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CreateProductRequest(
                                "", "", null, new BigDecimal("-1.00"), -5, null, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                // sku, name, unitPrice, reorderLevel, categoryId
                .andExpect(jsonPath("$.errors", hasSize(5)));

        assertThat(productRepository.count()).isZero();
    }

    @Test
    @DisplayName("PUT replaces every mutable field; PATCH only the supplied ones")
    void putReplacesPatchMerges() throws Exception {
        Category category = createCategory("Original");
        Category other = createCategory("Replacement");
        Product product = createProduct(category, new BigDecimal("50.00"), 7, true);

        mockMvc.perform(put("/api/products/" + product.getId())
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CreateProductRequest("PUT-1", "Renamed", null,
                                new BigDecimal("75.50"), 3, other.getId(), null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("PUT-1"))
                .andExpect(jsonPath("$.name").value("Renamed"))
                // description was omitted from the PUT body, so it is cleared
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.unitPrice").value(75.50))
                .andExpect(jsonPath("$.reorderLevel").value(3))
                .andExpect(jsonPath("$.categoryName").value("Replacement"));

        mockMvc.perform(patch("/api/products/" + product.getId())
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new UpdateProductRequest(
                                null, null, new BigDecimal("80.00"), null, null, null, null))))
                .andExpect(status().isOk())
                // Only unitPrice changed; everything else survives the PATCH.
                .andExpect(jsonPath("$.unitPrice").value(80.00))
                .andExpect(jsonPath("$.name").value("Renamed"))
                .andExpect(jsonPath("$.reorderLevel").value(3))
                .andExpect(jsonPath("$.sku").value("PUT-1"));
    }

    @Test
    @DisplayName("PUT to a SKU owned by another product conflicts, but keeping its own SKU is fine")
    void putSkuUniqueness() throws Exception {
        Category category = createCategory();
        Product first = createProduct(category);
        Product second = createProduct(category);

        mockMvc.perform(put("/api/products/" + second.getId())
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createRequest(first.getSku(), category.getId(), null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));

        mockMvc.perform(put("/api/products/" + second.getId())
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(createRequest(second.getSku(), category.getId(), null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Cordless Drill"));
    }

    @Test
    @DisplayName("DELETE soft-disables the product instead of removing the row")
    void deleteIsSoft() throws Exception {
        Product product = createProduct(createCategory());

        mockMvc.perform(delete("/api/products/" + product.getId())
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        assertThat(productRepository.findById(product.getId())).isPresent();
        mockMvc.perform(get("/api/products/" + product.getId())
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("product list supports search, category filter, active filter and pagination")
    void productListFilters() throws Exception {
        Category tools = createCategory("Tools");
        Category parts = createCategory("Parts");
        Product hammer = productRepository.save(Product.builder()
                .sku("HAM-1").name("Claw Hammer").unitPrice(new BigDecimal("12.00"))
                .reorderLevel(5).category(tools).active(true).build());
        productRepository.save(Product.builder()
                .sku("BLT-1").name("Hex Bolt").unitPrice(new BigDecimal("0.30"))
                .reorderLevel(100).category(parts).active(true).build());
        productRepository.save(Product.builder()
                .sku("OLD-1").name("Retired Saw").unitPrice(new BigDecimal("40.00"))
                .reorderLevel(1).category(tools).active(false).build());

        mockMvc.perform(get("/api/products").param("search", "hammer")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(hammer.getId()));

        mockMvc.perform(get("/api/products").param("search", "HAM-1")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/products").param("category", String.valueOf(tools.getId()))
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/products").param("active", "true")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/products").param("size", "2").param("page", "0")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false));

        mockMvc.perform(get("/api/products").param("size", "2").param("page", "1")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.last").value(true));
    }
}
