# 🏗️ Worker Attendance & Overtime Settlement Engine

A production-grade, highly resilient backend HRMS system built to automate workforce management, shift logging, and overtime settlement for construction site workers.

---

## 🛠️ Technology Stack & Infrastructure

![Java](https://img.shields.io/badge/Java-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-6DB33F?style=for-the-badge&logo=spring&logoColor=white)
![Hibernate](https://img.shields.io/badge/Hibernate-59666C?style=for-the-badge&logo=hibernate&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-316192?style=for-the-badge&logo=postgresql&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-%23DD0031.svg?style=for-the-badge&logo=redis&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-%230db7ed.svg?style=for-the-badge&logo=docker&logoColor=white)
![AWS](https://img.shields.io/badge/AWS-%23FF9900.svg?style=for-the-badge&logo=amazon-aws&logoColor=white)
![GitHub Actions](https://img.shields.io/badge/GitHub_Actions-2088FF?style=for-the-badge&logo=github-actions&logoColor=white)

*   **Language Runtime**: Java 17+ (Fully verified with Java 24 environment)
*   **Framework**: Spring Boot 2.7.18
*   **Database Integration**: Spring Data JPA & Hibernate ORM
*   **Database Instance**: Supabase Managed PostgreSQL
*   **Cache Registry**: Redis Cache
*   **Infrastructure**: Docker & AWS Elastic Beanstalk (CICD Deployment ready)

---

## 📐 System Architecture

```mermaid
graph TD
    Client["React Frontend / HTTP Clients"] -->|REST API Requests| Controller["Spring Boot API Controllers"]
    
    subgraph Spring Boot Application
        Controller -->|Service Calls| Service["Attendance & Overtime Services"]
        Service -->|Cache Lookups| Cache["Redis Cache Layer"]
        Service -->|Data Access| Repos["JPA Repository Layer"]
        
        Service -->|Publish Events| EventPublisher["Spring Application Event Publisher"]
        EventPublisher -->|Async Listening| Listener["Transactional Event Listener (AFTER_COMMIT)"]
    end
    
    Cache -->|Fallback Queries| DB[("PostgreSQL (Supabase)")]
    Repos -->|Query/Persist| DB
    Listener -->|Out-of-band Dispatch| NotificationService["SMS Notification Provider"]
```

---

## 🏆 Resolved Engineering Tickets

The development focuses on solving critical production system anomalies and optimizing database usage boundaries.

### 🔴 Ticket LF-201: CORS Blocks on Local/Staging Client
*   **Anomalies**: Frontend React client requests blocked by standard CORS policy.
*   **Solution**: Registered a servlet-level `CorsFilter` bean (`CorsConfig.java`) with parameterized origin limits, permitting secure local and external request routes.

### 🔴 Ticket LF-202: Redis Connection Outages & Database Graceful Fallback
*   **Anomalies**: Offline Redis instances crashed the application startup or runtime queries.
*   **Solution**: Implemented connection timeouts (`spring.redis.timeout=1000ms`) and a custom `CacheErrorHandler`. Handled cache lookups inside services using try-catch blocks to fallback automatically to database queries if Redis goes down.

### 🔴 Ticket LF-203: JPA N+1 Query & Pagination in Shift Logs
*   **Anomalies**: Fetching historical worker attendance list triggered multiple sub-queries, degrading API performance.
*   **Solution**: Configured all relations to `FetchType.LAZY` and utilized `@EntityGraph` annotation inside repositories to fetch joined records in a single round-trip. Handled pagination queries cleanly using Spring Data `Pageable` parameters.

### 🔴 Ticket LF-204: Decoupled SMS Notifications on Transaction Commit
*   **Anomalies**: SMS API failures rolled back valid database settlements, or database crashes sent duplicate SMS logs to workers.
*   **Solution**: Wrapped settlement business logic in atomic database transactions (`@Transactional`). Shifted SMS alerts to an event listener mapped to `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)`, ensuring workers are only notified after the transaction commits successfully.

### 🔴 Ticket LF-205: Supabase Connection Exhaustion Under High Load
*   **Anomalies**: Idle database pool connections closed prematurely on staging, leading to pool connection acquisition timeouts.
*   **Solution**: Separated high-latency REST calls from database transactions. Optimized HikariCP pooling limits (`max-lifetime=240000ms` and `keepalive-time=30000ms`) to match staging network constraints.

---

## ⚡ API Endpoints & Usage Examples

### 1. Register a Worker
```bash
curl -X POST http://localhost:8080/api/workers \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Ramesh Kumar",
    "phone": "9876543210",
    "designation": "MASON",
    "dailyWageRate": 800.00
  }'
```

### 2. Register a Construction Site
```bash
curl -X POST http://localhost:8080/api/sites \
  -H "Content-Type: application/json" \
  -d '{
    "siteName": "Greenfield Phase 2",
    "location": "Whitefield, Bengaluru"
  }'
```

### 3. Worker Clock-In
```bash
curl -X POST http://localhost:8080/api/attendance/clock-in \
  -H "Content-Type: application/json" \
  -d '{
    "workerId": 1,
    "siteId": 1
  }'
```

### 4. Worker Clock-Out (Calculates Overtime & Caps to 60h)
```bash
curl -X POST http://localhost:8080/api/attendance/clock-out \
  -H "Content-Type: application/json" \
  -d '{
    "workerId": 1
  }'
```

### 5. Fetch Active Workers (Reads from Redis Cache)
```bash
curl -X GET http://localhost:8080/api/attendance/active
```

### 6. Fetch Paginated Attendance History
```bash
curl -X GET "http://localhost:8080/api/attendance/log?workerId=1&from=2026-06-01&to=2026-06-30&page=0&size=5"
```

### 7. Fetch Overtime Summary for Worker & Month
```bash
curl -X GET "http://localhost:8080/api/overtime/summary/1?month=2026-06"
```

### 8. Settle Monthly Overtime for Worker
```bash
curl -X POST "http://localhost:8080/api/overtime/settle/1?month=2026-05"
```

---

## ⚙️ Running the Project

### 1. Requirements
*   Java SDK 17+
*   Maven 3.8+ (or Maven wrapper `./mvnw`)
*   Redis server running locally or in the cloud
*   Supabase or PostgreSQL instance

### 2. Properties Configuration (`application.properties`)
```properties
# PostgreSQL Database URL
spring.datasource.url=jdbc:postgresql://<host>:5432/postgres
spring.datasource.username=postgres
spring.datasource.password=<password>

# Redis Cache Configurations
spring.redis.host=localhost
spring.redis.port=6379
```

### 3. Execution Commands
```bash
# Run tests
./mvnw clean test

# Run application
./mvnw spring-boot:run
```

---

## 👤 Author
*   **Shubham Bhati** (Java Backend Engineer) - [LinkedIn](https://www.linkedin.com/in/bhatishubham) | [Portfolio](https://shubhambhati.is-a.dev)
