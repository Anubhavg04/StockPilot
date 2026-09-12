# StockPilot

StockPilot is a production-oriented Java/Spring Boot inventory and order management backend demonstrating enterprise backend engineering patterns such as stateless JWT authentication with refresh token rotation, role-based access control (RBAC), declarative transaction management, `@Version`-based optimistic locking with automated retry, distributed Redis caching, and an asynchronous Apache Kafka event-driven pipeline.

## Problem StockPilot Solves

Managing inventory across multiple distributed warehouses requires absolute transactional consistency to prevent overselling, stock corruption, or fulfillment bottlenecks. High-volume concurrent checkout requests can easily introduce race conditions if inventory counters are not guarded properly. StockPilot addresses these challenges by enforcing synchronous transactional boundaries and optimistic locking for core state mutations, maintaining an immutable append-only transaction ledger for complete auditability, offloading repetitive lookups to Redis, and publishing domain events to Kafka after successful commit to drive asynchronous notifications and downstream processes without degrading core latency.

## Core Features

- **Backend-Only Focus**: Pure modular backend service with RESTful APIs, zero UI dependencies, and OpenAPI specifications.
- **Authentication & Authorization**: Stateless JWT access tokens (15-minute default expiry) paired with cryptographically secure, opaque refresh tokens with automatic reuse detection and revocation.
- **Role-Based Access Control (RBAC)**: Fine-grained method-level security (`@PreAuthorize`) enforcing access across four distinct business personas (`ADMIN`, `WAREHOUSE_MANAGER`, `SALES_MANAGER`, `SUPPLIER`).
- **Product, Category & Warehouse Management**: Full lifecycle management with soft deletes, search specifications, and SKU uniqueness.
- **Inventory Ledger Model**: Every stock change is permanently recorded in an immutable `InventoryTransaction` ledger with transaction types (`RECEIPT`, `ADJUSTMENT`, `TRANSFER_OUT`, `TRANSFER_IN`, `RESERVATION`, `RELEASE`, `ISSUE`), reference IDs, and user attribution.
- **Order Lifecycle Engine**: Strict order state machine (`CREATED` -> `CONFIRMED` -> `PROCESSING` -> `PACKED` -> `SHIPPED` -> `DELIVERED` and `CANCELLED`) ensuring stock reservations and releases align with order progression.
- **Transactional Consistency**: Strict database transaction boundaries where inventory mutations execute under `Propagation.MANDATORY` when invoked during order transitions.
- **Concurrency Control**: Concurrency safety using JPA `@Version` optimistic locking combined with a configurable retry policy for contention resolution.
- **Distributed Caching**: Redis-backed cache layer with selective TTLs and automated cross-cache invalidation.
- **Event-Driven Architecture**: Decoupled domain event pipeline emitting events after transaction commit to Apache Kafka topics.

## Tech Stack

- **Runtime & Language**: Java 17
- **Application Framework**: Spring Boot 3.4.x (Spring MVC, Spring Data JPA, Spring Security, Spring Cache, Spring Kafka)
- **Primary Database**: PostgreSQL (production / containerized)
- **Testing Database**: In-memory H2 in PostgreSQL compatibility mode
- **Distributed Caching**: Redis (Spring Data Redis with Lettuce client)
- **Message Broker**: Apache Kafka (Spring Kafka with KRaft mode support)
- **Security & Tokens**: Spring Security 6 with JJWT (HMAC-SHA256)
- **API Documentation**: Springdoc OpenAPI 2.7.x / Swagger UI
- **Build & Packaging**: Maven, Multi-stage Docker

## Architecture Overview

StockPilot is architected as an in-process **modular monolith**. The codebase is organized into bounded domain packages (`auth`, `inventory`, `order`, `product`, `supplier`, `warehouse`, `user`, and `event`). 

Modules interact via well-defined internal service interfaces. Core state transitions (e.g., confirming an order and reserving physical stock) execute synchronously within a single atomic database transaction. Asynchronous downstream integration (such as low-stock threshold detection and supplier restock notifications) is completely decoupled from the synchronous path through Spring's transaction-bound event system and Apache Kafka.

## Architecture Diagram

```mermaid
graph TD
    Client["Client / API Consumer"] -->|"HTTPS / REST"| Security["Spring Security / JWT Filter"]
    Security -->|"Authenticated Request"| Controllers["REST Controllers"]
    Controllers -->|"DTOs"| Services["Service Layer"]
    
    Services -->|"Cache Lookups & Evictions"| Redis[("Redis Cache")]
    Services -->|"@Transactional"| JPA["JPA / Hibernate"]
    JPA -->|"PostgreSQL Dialect"| Postgres[("PostgreSQL Database")]
    
    Services -->|"emitAfterCommit()"| DomainEvents["DomainEventEmitter"]
    DomainEvents -.->|"ApplicationEventPublisher"| Forwarder["AFTER_COMMIT Event Forwarder"]
    Forwarder -->|"Async Publish"| Kafka[("Apache Kafka")]
    
    Kafka -->|"stockpilot.inventory"| InvListener["InventoryEventListener"]
    InvListener -->|"Detect Reorder Crossing"| DomainEvents
    
    Kafka -->|"stockpilot.notifications"| NotifListener["NotificationEventListener"]
    NotifListener -->|"Log / Route Restock"| SupplierDispatch["Supplier Restock Notification"]
```

## Module Overview

The application comprises cohesive modules:
- `auth`: JWT creation/validation, token rotation, user registration, and security filters.
- `user`: User entity, password encoding with BCrypt, and role definitions.
- `product`: Product catalog, categories, SKU management, and search queries.
- `supplier`: Supplier lifecycle management and status tracking (`ACTIVE`, `INACTIVE`, `SUSPENDED`).
- `warehouse`: Physical warehouse locations, capacities, and active status.
- `inventory`: Physical stock tracking per product-warehouse, ledger operations, and transfer logic.
- `order`: Order creation, line item management, total calculation, and state transition machine.
- `event`: Event envelopes, domain event publishers, Kafka configuration, and listeners.
- `common`: Global exception handling, pagination builders, and optimistic locking retry engine.

## Authentication + RBAC

Authentication utilizes stateless Bearer tokens generated via JJWT:
- **Access Tokens**: Short-lived (15 minutes) signed with HMAC-SHA256, carrying user ID, email, and assigned role claims.
- **Refresh Tokens**: Long-lived (7 days), stored securely as SHA-256 hashes in the database. Token rotation is enforced on every use; utilizing an already-revoked refresh token triggers revocation of the entire family.
- **Role-Based Access Control**: Configured using `@EnableMethodSecurity`. Endpoint access is restricted per business function:
  - `ADMIN`: Full administrative access to all resources and user configuration.
  - `WAREHOUSE_MANAGER`: Receives stock, adjusts quantities, transfers between warehouses, and updates warehouse attributes.
  - `SALES_MANAGER`: Creates and advances orders, cancels orders, and manages catalog categories and products.
  - `SUPPLIER`: Restricted portal for reading associated inventory levels and receiving restock notices.

## Product / Supplier / Warehouse Management

- **Products**: Managed with unique SKU enforcement, active status toggling, and reorder levels. Queries support pagination and dynamic search filters.
- **Categories**: Hierarchical organizational classification with soft-delete capabilities.
- **Suppliers**: Partner tracking with status transitions and contact person metadata.
- **Warehouses**: Multi-facility support tracked by unique facility codes and geographic data.

## Inventory Model

Stock is tracked in the `Inventory` aggregate keyed by a unique composite constraint on `(product_id, warehouse_id)`. Each row maintains two discrete non-negative quantities:
- `availableQuantity`: Stock physically present and unreserved, available for new customer orders.
- `reservedQuantity`: Stock committed to confirmed orders awaiting packing and shipment.
Total on-hand stock equals `availableQuantity + reservedQuantity`. The database enforces a CHECK constraint ensuring neither column falls below zero.

## Inventory Transaction Ledger

Stock mutations are never performed without an accompanying ledger entry. The `InventoryTransaction` entity provides an immutable, append-only audit trail capturing:
- `transactionType`: `RECEIPT`, `ADJUSTMENT`, `TRANSFER_OUT`, `TRANSFER_IN`, `RESERVATION`, `RELEASE`, or `ISSUE`.
- `quantityChange`: Signed integer representing the stock delta.
- `availableAfter` & `reservedAfter`: Point-in-time snapshot of the inventory balances immediately following the mutation.
- `referenceType` & `referenceId`: Upstream context link (e.g., `ORDER`, order ID, or transfer partner warehouse).
- `performedByUserId`: Audit attribution of the initiating user.

## Order Lifecycle

Orders progress through a strict state machine governed by `OrderOperationService`:

```mermaid
stateDiagram-v2
    [*] --> CREATED: Create Order
    CREATED --> CONFIRMED: Confirm (Reserves Stock)
    CONFIRMED --> PROCESSING: Process
    PROCESSING --> PACKED: Pack
    PACKED --> SHIPPED: Ship (Issues Stock)
    SHIPPED --> DELIVERED: Deliver
    
    CREATED --> CANCELLED: Cancel
    CONFIRMED --> CANCELLED: Cancel (Releases Stock)
    PROCESSING --> CANCELLED: Cancel (Releases Stock)
    PACKED --> CANCELLED: Cancel (Releases Stock)
    
    DELIVERED --> [*]
    CANCELLED --> [*]
```

- When an order transitions to `CONFIRMED`, `inventoryOperations.reserve()` locks the required quantities.
- If an order is cancelled prior to shipment, `inventoryOperations.release()` returns the reserved quantities to available stock.
- When an order transitions to `SHIPPED`, `inventoryOperations.issue()` deducts the items from reserved stock and permanently closes inventory commitment.

## Transactional Consistency

Data consistency between orders and inventory is synchronous and non-negotiable:
- Methods `reserve()`, `release()`, and `issue()` in `InventoryOperationService` are annotated with `@Transactional(propagation = Propagation.MANDATORY)`.
- If an inventory reservation fails (due to insufficient stock or concurrent modification), the encompassing order transition transaction rolls back completely.
- Stock mutations are never deferred to Kafka; Kafka is used strictly for downstream read-only side effects.

## Concurrency / Optimistic Locking

To handle high-volume concurrent updates without database deadlocks or pessimistic database locking:
- The `Inventory` and `Order` entities include a JPA `@Version long version` column.
- Concurrent updates to the same stock row trigger Hibernate's `ObjectOptimisticLockingFailureException`.
- The `OptimisticLockingRetry.execute()` utility catches optimistic locking conflicts and transparently retries the entire operation up to a configured threshold (`stockpilot.inventory.optimistic-retry-attempts: 3`) before surfacing an HTTP 409 Conflict.

## Redis Caching Strategy

Distributed caching via Redis minimizes database load for frequently read, slowly changing resources:
- Cache names: `productById` (TTL: 300s), `warehouseById` (TTL: 600s), `categoryById` (TTL: 600s), `supplierById` (TTL: 600s), and `inventoryByProduct` (TTL: 30s).
- Mutations on products or warehouses trigger targeted `@CacheEvict` operations alongside cross-cache eviction on `inventoryByProduct` to prevent stale denormalized responses.
- When `stockpilot.redis.enabled=false`, Spring automatically falls back to an in-memory `ConcurrentMapCacheManager`, enabling zero-infrastructure local execution and testing.

## Kafka Event Flow

Domain events decouple business transactions from alerting and supplier workflows:

```mermaid
sequenceDiagram
    participant OS as OrderOperationService
    participant IS as InventoryOperationService
    participant DB as PostgreSQL
    participant DE as DomainEventEmitter
    participant DEF as DomainEventForwarder
    participant KF as Kafka Publisher
    participant C1 as InventoryEventListener
    participant C2 as NotificationEventListener

    OS->>DB: Begin Transaction
    OS->>IS: reserve()
    IS->>DB: Update Stock & Insert Ledger Txn
    IS->>DE: emitAfterCommit(StockChangedEvent)
    OS->>DB: Update Order Status to CONFIRMED
    OS->>DE: emitAfterCommit(OrderStatusChangedEvent)
    OS->>DB: Commit Transaction
    
    Note over DB,DEF: Transaction Committed Successfully
    DEF->>KF: publish(StockChangedEvent)
    DEF->>KF: publish(OrderStatusChangedEvent)
    
    KF->>C1: Consume stockpilot.inventory
    Note over C1: Check if crossed reorder level
    C1->>DE: emitAfterCommit(LowStockDetectedEvent)
    DEF->>KF: publish(LowStockDetectedEvent)
    
    KF->>C2: Consume stockpilot.notifications
    Note over C2: Resolve supplier & log restock request
```

1. Business services invoke `DomainEventEmitter.emitAfterCommit()`.
2. `DomainEventForwarder` listens with `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)`.
3. If the database transaction rolls back, **no events are emitted**.
4. Once committed, `KafkaDomainEventPublisher` publishes events to topics:
   - `stockpilot.orders`: `OrderCreatedEvent`, `OrderStatusChangedEvent`
   - `stockpilot.inventory`: `StockChangedEvent`
   - `stockpilot.notifications`: `LowStockDetectedEvent`, `RestockRequestedEvent`
5. Consumers process events with automated error handling, exponential backoffs, and Dead Letter Topics (`.DLT`).

## Testing Overview

StockPilot maintains a comprehensive automated integration test suite:
- **Test Count**: 89 integration tests (100% pass rate).
- **Isolation**: Runs against an in-memory H2 database using PostgreSQL compatibility mode (`MODE=PostgreSQL`).
- **Zero External Infrastructure Required**: Redis and Kafka auto-configurations are excluded in `application-test.yml`, using in-memory fallbacks and logging publishers.
- **Coverage**:
  - `AuthFlowIntegrationTest`: Registration, login, token refresh rotation, revocation, invalid credentials, and account lockout.
  - `RbacIntegrationTest`: Full role-to-endpoint access matrix across all HTTP verbs.
  - `ProductCategoryIntegrationTest`: CRUD, soft deletion, uniqueness constraints, filtering, and pagination.
  - `SupplierWarehouseIntegrationTest`: Partner lifecycle, warehouse constraints, and status updates.
  - `InventoryOperationsIntegrationTest`: Stock receipts, adjustments, transfers, reservations, and ledger validations.
  - `OrderLifecycleIntegrationTest`: Full order state machine, stock deduction, pricing immutability, and cancellation stock release.
  - `DomainEventEmissionIntegrationTest`: Post-commit event emission, threshold crossing calculations, topic mappings, and JSON serialization.

## Swagger/OpenAPI

Interactive API documentation and schema exploration are provided out-of-the-box:
- **Swagger UI**: `http://localhost:8080/swagger-ui.html`
- **OpenAPI JSON**: `http://localhost:8080/v3/api-docs`
- Configured with Bearer JWT authentication scheme for direct testing within the browser.

## Environment Variables

Configured via `application.yml` and overridable via `.env`:

| Variable | Description | Default |
|---|---|---|
| `SERVER_PORT` | Application HTTP port | `8080` |
| `DB_HOST` | PostgreSQL host | `localhost` |
| `DB_PORT` | PostgreSQL port | `5432` |
| `DB_NAME` | Database name | `stockpilot` |
| `DB_USER` | Database username | `stockpilot` |
| `DB_PASSWORD` | Database password | `stockpilot_secret` |
| `JWT_SECRET` | HMAC-SHA256 secret key | *(development fallback)* |
| `JWT_ACCESS_EXPIRATION` | Access token lifetime in ms | `900000` (15 min) |
| `JWT_REFRESH_EXPIRATION` | Refresh token lifetime in ms | `604800000` (7 days) |
| `REDIS_ENABLED` | Enable distributed caching | `false` |
| `REDIS_HOST` | Redis host address | `localhost` |
| `REDIS_PORT` | Redis port | `6379` |
| `KAFKA_ENABLED` | Enable Kafka event publisher & listeners | `false` |
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka broker list | `localhost:9092` |
| `INVENTORY_RETRY_ATTEMPTS` | Max retries for optimistic lock conflicts | `3` |

## Running Locally

### Prerequisites
- Java 17 JDK
- Maven 3.9+ (or included Maven wrapper `./mvnw`)
- Docker & Docker Compose (optional, for dependencies)

### Option 1: Standalone (H2 In-Memory)
Run with zero dependencies (uses in-memory database, in-memory cache, and disabled Kafka):
```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=test
```

### Option 2: Full Local Environment with Docker Compose
Start PostgreSQL, Redis, and Kafka:
```bash
docker compose up -d
```
Run the application with PostgreSQL and local infrastructure:
```bash
./mvnw spring-boot:run
```

## Docker / docker-compose

### Application Containerization
The repository provides a multi-stage `Dockerfile`:
- **Build Stage**: Eclipse Temurin 17 JDK Jammy compiling the JAR.
- **Runtime Stage**: Eclipse Temurin 17 JRE Jammy slim runtime executing as a non-privileged `spring` user.

Build the application image:
```bash
docker build -t stockpilot:latest .
```

Run the container:
```bash
docker run -p 8080:8080 \
  -e DB_HOST=host.docker.internal \
  -e JWT_SECRET=production-grade-random-secret-key-at-least-256-bits \
  stockpilot:latest
```

### Infrastructure Compose
The included `docker-compose.yml` provisions:
- `postgres`: PostgreSQL 16 on port `5432` with health checks and persistent volume.
- `redis`: Redis 7 Alpine on port `6379` with health checks.
- `kafka`: Bitnami Kafka 3.7 running in KRaft mode (no Zookeeper required) on port `9092`.

## Repository Structure

```
.
├── .github/
│   └── workflows/
│       └── ci.yml               # GitHub Actions CI build & test workflow
├── src/
│   ├── main/
│   │   ├── java/com/stockpilot/app/
│   │   │   ├── auth/            # Authentication, JWT, and security configuration
│   │   │   ├── common/          # Global exceptions, pagination, retry utilities
│   │   │   ├── event/           # Domain events, publisher, listeners, Kafka config
│   │   │   ├── inventory/       # Inventory entities, ledger, operation services
│   │   │   ├── order/           # Order aggregate, state machine, line items
│   │   │   ├── product/         # Products, categories, specifications
│   │   │   ├── supplier/        # Supplier lifecycle management
│   │   │   ├── warehouse/       # Warehouse entities and services
│   │   │   └── user/            # User entity and role definitions
│   │   └── resources/
│   │       ├── application.yml  # Main application configuration
│   │       └── application-dev.yml
│   └── test/
│       ├── java/com/stockpilot/app/
│       │   ├── auth/            # Auth & RBAC integration tests
│       │   ├── event/           # Domain event emission integration test
│       │   ├── inventory/       # Stock operations integration tests
│       │   ├── order/           # Order lifecycle integration tests
│       │   ├── product/         # Catalog integration tests
│       │   ├── supplier/        # Supplier/warehouse integration tests
│       │   └── support/         # Abstract integration test base
│       └── resources/
│           └── application-test.yml # Isolated test configuration
├── Dockerfile                   # Multi-stage production container definition
├── docker-compose.yml           # Local infrastructure stack (Postgres, Redis, Kafka)
├── pom.xml                      # Maven project descriptor
└── README.md                    # Project documentation
```

## Known Limitations

- **At-Most-Once Event Delivery**: Domain events are published `AFTER_COMMIT`. While this guarantees no events are sent for failed or rolled-back transactions, if the application crashes between database commit and Kafka network dispatch, an event could be lost. A full Transactional Outbox pattern would provide strictly at-least-once delivery.
- **Supplier Notification Delivery**: The `NotificationEventListener` currently processes restock requirements by logging structured operational alerts. Live delivery channels (SMTP/SES for email, outbound webhooks) are designed as downstream consumers of the `stockpilot.notifications` topic.
- **Analytics & Forecasting**: Inventory forecasting and demand velocity metrics are not yet implemented.

## Future Improvements

- Implement a database-backed Transactional Outbox table and polling publisher/Debezium CDC connector.
- Integrate Flyway or Liquibase for versioned database schema migrations.
- Add an explicit access token blocklist in Redis for immediate revocation prior to natural 15-minute token expiry.
- Introduce Prometheus / Grafana metrics dashboards utilizing Spring Boot Actuator.
