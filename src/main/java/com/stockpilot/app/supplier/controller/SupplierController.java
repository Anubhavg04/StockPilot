package com.stockpilot.app.supplier.controller;

import com.stockpilot.app.common.response.PageResponse;
import com.stockpilot.app.common.util.PageableBuilder;
import com.stockpilot.app.supplier.dto.SupplierRequest;
import com.stockpilot.app.supplier.dto.SupplierResponse;
import com.stockpilot.app.supplier.dto.UpdateSupplierStatusRequest;
import com.stockpilot.app.supplier.entity.SupplierStatus;
import com.stockpilot.app.supplier.service.SupplierService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/suppliers")
@RequiredArgsConstructor
@Tag(name = "Suppliers")
public class SupplierController {

    private final SupplierService supplierService;

    @GetMapping
    @Operation(summary = "List suppliers (paginated, filter by status, search by name)")
    public PageResponse<SupplierResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "name") String sort,
            @RequestParam(defaultValue = "asc") String direction,
            @RequestParam(required = false) SupplierStatus status,
            @RequestParam(required = false) String search) {
        Pageable pageable = PageableBuilder.of(page, size, sort, direction);
        Page<SupplierResponse> result = supplierService.list(status, search, pageable).map(SupplierResponse::from);
        return PageResponse.from(result);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a supplier by id")
    public SupplierResponse get(@PathVariable Long id) {
        return supplierService.getResponse(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a supplier")
    public SupplierResponse create(@Valid @RequestBody SupplierRequest request) {
        return SupplierResponse.from(supplierService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update a supplier")
    public SupplierResponse update(@PathVariable Long id, @Valid @RequestBody SupplierRequest request) {
        return SupplierResponse.from(supplierService.update(id, request));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Change a supplier's status (ACTIVE/INACTIVE/SUSPENDED)")
    public SupplierResponse updateStatus(@PathVariable Long id,
                                         @Valid @RequestBody UpdateSupplierStatusRequest request) {
        return SupplierResponse.from(supplierService.updateStatus(id, request.status()));
    }
}
