# Worker Attendance & Overtime Settlement Engine

This is a backend HRMS system built with **Java 17 (compiled and tested with JDK 24) + Spring Boot 2.7.18 + JPA/Hibernate + Supabase (PostgreSQL) + Redis Caching**. It implements a workforce management engine for site workers and resolves five production tickets (LF-201 through LF-205).

---

## Technical Stack & Infrastructure
- **Java**: Version 17+ (Fully verified with Java 24 runtime environment)
- **Spring Boot**: 2.7.18
- **ORM/JPA**: Hibernate
- **Database**: PostgreSQL (Supabase)
- **Cache**: Redis

---

## Forked Repository & Rationale
**Forked Repository**: `amigoscode/spring-boot-fullstack-professional`  
**Rationale**: This repository was chosen because it provides a clean, minimalistic Spring Boot and JPA framework with pre-established database configurations. This allows us to focus directly on schema design, caching strategies, transaction management, and resolving production tickets.

---

## AI Tools & Collaboration
- **AI Tool Used**: Gemini 3.5 (Flash/Medium)
- **Purpose**: Primarily used as an assistant for planning, brainstorming edge cases for calculations, identifying standard Spring patterns (such as `@TransactionalEventListener`), and generating initial draft classes. All code logic, transaction boundaries, and failover pathways were structured manually to ensure standard-issue, production-ready, readable Java code.

---

## Design Decisions & Architecture

### 1. Schema Trade-offs
- **Lazy Loading**: All `@ManyToOne` and `@OneToOne` relationships on `AttendanceLog` and `OvertimeEntry` are explicitly marked `FetchType.LAZY`. This avoids automatic eager loads of `Worker` and `Site` tables, solving potential performance bottlenecks and memory overheads.
- **Indexes**: Added database-level constraints and composite indexes in `@Table` (e.g. `(worker_id, clock_in)` and `(worker_id, settlement_status)`) to ensure rapid querying for historical reports and monthly calculations.
- **Capped Overtime in Entry vs Log**: The `AttendanceLog` captures raw, actual overtime worked in a shift. The `OvertimeEntry` captures the capped overtime hours under the 60-hour monthly limit. This allows supervisors to audit actual work while ensuring payroll calculations adhere strictly to the budget cap.

### 2. Caching Strategy (Redis & Failover)
- **Active Workers Cache**: Clocked-in workers are stored as individual keys `active_worker:{workerId}` holding JSON data, with a TTL of 16 hours. When a key expires, the worker is automatically removed from the active cache.
- **Graceful Fallback**: If Redis goes down, the system does not crash. A custom `CacheErrorHandler` intercepts cache failures and logs them. The `/api/attendance/active` endpoint catches Redis exceptions and query timeouts and seamlessly queries the database (`clockOut IS NULL`) to build the response.
- **Cache Invalidation**: On a worker profile update, the system checks for and evicts the corresponding `active_worker:{workerId}` key from Redis, ensuring no stale worker details are returned in active queries.

### 3. Future Improvements
- **Outbox Pattern**: Instead of direct SMS dispatch in the transaction listener, we would implement a transactional outbox pattern to log SMS requests in the DB and dispatch them asynchronously via a worker process (ensuring 100% notification reliability even during SMS provider crashes).
- **Batch Processing**: Settle endpoint currently iterates through pending entries. Under high-scale conditions, we would perform a bulk update statement in JPQL to settle records in a single database round-trip.

---

## Production Tickets Resolved

### TICKET LF-201: CORS Blocked
- **Fix**: Created `CorsConfig.java` registering a servlet-level `CorsFilter` bean. This ensures CORS headers and preflight `OPTIONS` requests are handled and allowed before Spring Security or other filters evaluate the request. Allowed origins are dynamically configured using properties (`app.cors.allowed-origins`).

### TICKET LF-202: Redis Startup Crash & Resilience
- **Fix**: Configured explicit connection timeouts (`spring.redis.timeout=1000ms`) in properties. Created `RedisConfig` extending `CachingConfigurerSupport` and registered a `CacheErrorHandler` to intercept cache exceptions, ensuring the app degrades gracefully to database operations when Redis is offline. Manual Redis lookups inside `AttendanceService` are wrapped in try-catch fallbacks to query database active records.

### TICKET LF-203: N+1 Query & Pagination in Logs
- **Fix**: Reconfigured `AttendanceLog` relations to `FetchType.LAZY`. Modified `AttendanceRepository` to use `@EntityGraph(attributePaths = {"worker", "site"})` so that the worker and site data are loaded in a single join query. Handled `Pageable` parameters through the controller and service layer, returning a structured metadata wrapper (`PageResponse`).

### TICKET LF-204: Transaction Rollback & Decoupled SMS
- **Fix**: Wrapped the settlement logic in an atomic database transaction using `@Transactional(rollbackFor = Exception.class)`. To prevent premature SMS dispatch on transaction failure, we publish an `OvertimeSettledEvent`. An `OvertimeSettledEventListener` intercepts this event using `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)`, guaranteeing the SMS is sent only after successful database commit.

### TICKET LF-205: Database Connection Exhaustion on Staging
- **Fix**: Decoupled the external API call from the database transaction boundary in `OvertimeService` by performing the REST call *before* checking out a DB transaction. Configured a `RestTemplate` with 3-second connection and read timeouts. Tuned HikariCP properties (`max-lifetime=240000ms`, `keepalive-time=30000ms`) in `application-staging.properties` to prevent Supabase from killing idle pool connections.

---

## Setup & Running Instructions

### 1. Prerequisites
- **Java**: JDK 17+ installed.
- **Maven**: Ensure maven is installed or use the provided `./mvnw` wrapper.
- **Supabase**: A PostgreSQL instance (Free tier project from Supabase).
- **Redis**: A local running Redis server or cloud Redis instance.

### 2. Configuration (`application.properties`)
Modify `src/main/resources/application.properties` (or set environment variables) to point to your Supabase and Redis instances:
```properties
# Supabase PostgreSQL Connection
spring.datasource.url=jdbc:postgresql://<your-supabase-host>:5432/postgres
spring.datasource.username=postgres
spring.datasource.password=<your-supabase-password>

# Redis Caching Connection
spring.redis.host=localhost
spring.redis.port=6379
spring.redis.password=
```

For staging environments, run with the staging profile active (uses PgBouncer connection pooler on port 6543):
```properties
spring.profiles.active=staging
```

### 3. Build and Test
Run the test suite to verify all business rules:
```bash
./mvnw clean test
```

### 4. Running the Application
Start the Spring Boot server:
```bash
./mvnw spring-boot:run
```
The server will start on port `8080`.

---

## API Endpoints & Curl Examples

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
