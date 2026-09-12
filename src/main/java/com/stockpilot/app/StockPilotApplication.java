package com.stockpilot.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * StockPilot — Inventory, Warehouse, Supplier and Order Management Platform.
 *
 * <p>A modular monolith: each business domain (auth, user, product, supplier,
 * warehouse, inventory, order, notification, analytics) owns its controller,
 * service, repository, entity and DTO layers, with shared infrastructure in
 * {@code common}.
 */
@SpringBootApplication
@EnableJpaAuditing
@ConfigurationPropertiesScan
public class StockPilotApplication {

    public static void main(String[] args) {
        SpringApplication.run(StockPilotApplication.class, args);
    }
}
