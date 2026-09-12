package com.stockpilot.app.warehouse.controller;

import com.stockpilot.app.common.response.PageResponse;
import com.stockpilot.app.common.util.PageableBuilder;
import com.stockpilot.app.warehouse.dto.WarehouseRequest;
import com.stockpilot.app.warehouse.dto.WarehouseResponse;
import com.stockpilot.app.warehouse.service.WarehouseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/warehouses")
@RequiredArgsConstructor
@Tag(name = "Warehouses")
public class WarehouseController {

    private final WarehouseService warehouseService;

    @GetMapping
    @Operation(summary = "List warehouses (paginated, filter by active, search by code/name)")
    public PageResponse<WarehouseResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "name") String sort,
            @RequestParam(defaultValue = "asc") String direction,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) String search) {
        Pageable pageable = PageableBuilder.of(page, size, sort, direction);
        Page<WarehouseResponse> result = warehouseService.list(active, search, pageable).map(WarehouseResponse::from);
        return PageResponse.from(result);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a warehouse by id")
    public WarehouseResponse get(@PathVariable Long id) {
        return warehouseService.getResponse(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a warehouse")
    public WarehouseResponse create(@Valid @RequestBody WarehouseRequest request) {
        return WarehouseResponse.from(warehouseService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update a warehouse")
    public WarehouseResponse update(@PathVariable Long id, @Valid @RequestBody WarehouseRequest request) {
        return WarehouseResponse.from(warehouseService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Soft-disable a warehouse")
    public WarehouseResponse disable(@PathVariable Long id) {
        return WarehouseResponse.from(warehouseService.setActive(id, false));
    }
}
