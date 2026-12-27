# ScanCost — SQL Query Performance Analyzer

A Java and Spring Boot developer tool for inspecting PostgreSQL execution plans, identifying potential query bottlenecks, running controlled benchmarks and saving analysis reports.

**Status:** Project blueprint — implementation pending. Follow the steps below in order. The snippets are starting points, not a complete, already-tested application.

## Contents

1. [Project objective and scope](#1-project-objective-and-scope)
2. [Technology and installation](#2-technology-and-installation)
3. [Create the Spring Boot project](#3-create-the-spring-boot-project)
4. [Set up PostgreSQL](#4-set-up-postgresql)
5. [Configure the application](#5-configure-the-application)
6. [Project structure and architecture](#6-project-structure-and-architecture)
7. [Implement the backend](#7-implement-the-backend)
8. [Implement the frontend](#8-implement-the-frontend)
9. [Testing and benchmarking](#9-testing-and-benchmarking)
10. [Run, debug and release](#10-run-debug-and-release)
11. [30-day development checklist](#11-30-day-development-checklist)
12. [Interview preparation](#12-interview-preparation)

## 1. Project objective and scope

### Problem

SQL queries can be logically correct but slow as data grows. Developers need to understand which operations the database performs, whether indexes may help, and whether a proposed change really improves performance.

### User workflow

1. Start ScanCost on a laptop.
2. Type or paste a supported SELECT query against a supplied PostgreSQL demo database.
3. Click **Analyze** to retrieve an estimated execution plan.
4. View the plan tree, cost, scan types, estimated row counts and findings.
5. Optionally click **Benchmark** to run a read-only execution on synthetic data.
6. Compare baseline results with results after a developer manually applies a proposed optimization to the demo database.
7. Save, revisit and export the results.

### MVP acceptance criteria

- [ ] A local web application starts successfully.
- [ ] A valid, supported SELECT produces a PostgreSQL JSON execution plan.
- [ ] Invalid or unsupported SQL is rejected before execution.
- [ ] The plan is converted into a readable tree and useful observations.
- [ ] Findings distinguish facts from hypotheses: a sequential scan is not automatically a problem.
- [ ] A safe benchmark reports actual PostgreSQL execution time in milliseconds.
- [ ] Results can be saved, listed, viewed, deleted and exported as JSON.
- [ ] A reproducible experiment compares performance before and after a manual index creation.
- [ ] Automated tests and a GitHub README demonstrate honest results.

**Not in v1:** public multi-user SQL execution, arbitrary database connections, automatic index creation, AI-generated query rewrites, authentication, billing, MySQL, Kubernetes or production database access. Add features only after the MVP passes its tests.

## 2. Technology and installation

| Tool | Choice | Purpose |
| --- | --- | --- |
| JDK | Java 21 LTS | Language and runtime |
| Framework | Spring Boot 3.5.x stable patch | HTTP API, configuration, dependency injection |
| Build tool | Maven Wrapper | Reproducible builds |
| Database | PostgreSQL 17 | Plans, benchmark data, report storage |
| Database access | JDBC + Spring Data JPA | Read-only target access and report persistence |
| SQL parser | JSqlParser 5.3 | SQL syntax tree and supported-query validation |
| JSON parser | Jackson, included by Spring Web | Parse EXPLAIN JSON |
| Frontend | HTML, CSS, vanilla JavaScript | Local dashboard, no Node.js required |
| Tests | JUnit 5, Mockito, Spring Boot Test | Automated tests |
| Version control | Git + GitHub | Commits, documentation and sharing |

Install:
- [Java 21 (Temurin)](https://adoptium.net/)
- [IntelliJ IDEA](https://www.jetbrains.com/idea/download/) or VS Code with Java extensions
- [PostgreSQL](https://www.postgresql.org/download/) with psql (pgAdmin is optional)
- [Git](https://git-scm.com/downloads)
- Optional: [Postman](https://www.postman.com/downloads/) for API tests

In Windows PowerShell verify:

```powershell
java -version
javac -version
git --version
psql --version
```

If psql is not on PATH, use PostgreSQL's SQL Shell or add the installed PostgreSQL bin directory to PATH. Use the Maven Wrapper included with the generated project; a separate Maven installation is not required.

## 3. Create the Spring Boot project

Open [Spring Initializr](https://start.spring.io/).

| Field | Value |
| --- | --- |
| Project | Maven |
| Language | Java |
| Spring Boot | Latest available stable 3.5.x (no SNAPSHOT/M milestone) |
| Group | com.scancost |
| Artifact / Name | scancost |
| Description | SQL Query Performance Analyzer |
| Package | com.scancost |
| Packaging | Jar |
| Java | 21 |

Select the following dependencies:
- Spring Web
- Spring Data JPA
- PostgreSQL Driver
- Validation
- Spring Boot DevTools
- Spring Boot Actuator

Generate the ZIP, extract it into a folder called `scancost`, and open the folder containing `pom.xml` in IntelliJ.

Keep the generated parent version and add JSqlParser manually. Your dependencies section should be:

```xml
<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-data-jpa</artifactId>
    </dependency>
    <dependency>
        <groupId>org.postgresql</groupId>
        <artifactId>postgresql</artifactId>
        <scope>runtime</scope>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-validation</artifactId>
    </dependency>
    <dependency>
        <groupId>com.github.jsqlparser</groupId>
        <artifactId>jsqlparser</artifactId>
        <version>5.3</version>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-devtools</artifactId>
        <scope>runtime</scope>
        <optional>true</optional>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-actuator</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-test</artifactId>
        <scope>test</scope>
    </dependency>
</dependencies>
```

There is no need for an additional JDBC starter: Spring Data JPA includes it. Reload Maven in IntelliJ or run:

```powershell
.\mvnw.cmd -v
.\mvnw.cmd dependency:tree
```

On Linux/macOS replace `.\mvnw.cmd` with `./mvnw`.

## 4. Set up PostgreSQL

Use two separate databases on your local PostgreSQL instance:

- `scancost_reports`: ScanCost's internal analysis history (writable by report user).
- `scancost_demo`: isolated synthetic target data (read-only for the analyzer).

Do not use production data, customer records or administrator credentials in the app.

### 4.1 Create roles and databases

Open psql as the local PostgreSQL administrator:

```powershell
psql -U postgres -d postgres
```

Run these statements once:

```sql
CREATE ROLE scancost_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;
CREATE ROLE scancost_reader LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;
```

Set unique local passwords interactively using psql:

```text
\password scancost_app
\password scancost_reader
```

Then execute:

```sql
CREATE DATABASE scancost_reports OWNER scancost_app;
CREATE DATABASE scancost_demo;
REVOKE ALL ON DATABASE scancost_reports FROM PUBLIC;
REVOKE ALL ON DATABASE scancost_demo FROM PUBLIC;
GRANT CONNECT ON DATABASE scancost_demo TO scancost_reader;
ALTER ROLE scancost_reader IN DATABASE scancost_demo SET default_transaction_read_only = on;
ALTER ROLE scancost_reader IN DATABASE scancost_demo SET statement_timeout = '5s';
ALTER ROLE scancost_reader IN DATABASE scancost_demo SET lock_timeout = '1s';
ALTER ROLE scancost_reader IN DATABASE scancost_demo SET search_path = demo, pg_catalog;
```

### 4.2 Build a synthetic dataset

Switch database as the administrator using psql:

```text
\connect scancost_demo
```

Save the following as `database/demo-schema.sql` (do not run it twice without resetting the disposable demo database):

```sql
CREATE SCHEMA demo;
REVOKE ALL ON SCHEMA demo FROM PUBLIC;
GRANT USAGE ON SCHEMA demo TO scancost_reader;

CREATE TABLE demo.customers (
    id BIGINT PRIMARY KEY,
    name TEXT NOT NULL
);
CREATE TABLE demo.orders (
    id BIGINT PRIMARY KEY,
    customer_id BIGINT NOT NULL REFERENCES demo.customers(id),
    amount NUMERIC(10,2) NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at DATE NOT NULL
);

INSERT INTO demo.customers
SELECT n, 'Customer ' || n
FROM generate_series(1, 10000) AS n;

INSERT INTO demo.orders
SELECT n,
       ((n * 17) % 10000) + 1,
       ((n % 10000) / 10.0)::numeric(10,2),
       CASE WHEN n % 4 = 0 THEN 'PENDING' ELSE 'PAID' END,
       DATE '2025-01-01' + (n % 365)
FROM generate_series(1, 500000) AS n;

GRANT SELECT ON demo.customers, demo.orders TO scancost_reader;
ANALYZE demo.customers;
ANALYZE demo.orders;
```

Run the file from psql with `\i database/demo-schema.sql` if launched in the project directory, or paste the SQL. On a slower laptop, start with 50,000 orders and increase later.

### 4.3 Verify the target permissions

Sign in as the reader:

```powershell
psql -U scancost_reader -d scancost_demo -h localhost
```

```sql
SELECT COUNT(*) FROM demo.orders;
EXPLAIN (FORMAT JSON)
SELECT id, amount FROM demo.orders WHERE customer_id = 105;
```

Expected: read succeeds. A CREATE TABLE or DELETE attempt must fail; verify only in the isolated demo. Never use the report writer or postgres admin account to execute user-supplied SQL. Exit using `\q`.

## 5. Configure the application

Edit `src/main/resources/application.properties`:

```properties
spring.application.name=scancost
server.address=127.0.0.1
server.port=8080

# Internal reports database: JPA manages our own records only.
spring.datasource.url=jdbc:postgresql://localhost:5432/scancost_reports
spring.datasource.username=scancost_app
spring.datasource.password=${SCANCOST_APP_PASSWORD}
spring.jpa.hibernate.ddl-auto=update
spring.jpa.open-in-view=false

# Separate, read-only target connection handled by TargetDatabaseClient.
scancost.target.url=jdbc:postgresql://localhost:5432/scancost_demo
scancost.target.username=scancost_reader
scancost.target.password=${SCANCOST_READER_PASSWORD}

management.endpoints.web.exposure.include=health
management.endpoint.health.show-details=never
```

For local development only, Hibernate `ddl-auto=update` creates the report table once the entity exists. For a later production release, adopt Flyway and switch to `validate`.

In the same PowerShell session that will start Spring Boot, provide the actual passwords:

```powershell
$env:SCANCOST_APP_PASSWORD = Read-Host "Reports database password"
$env:SCANCOST_READER_PASSWORD = Read-Host "Demo reader password"
.\mvnw.cmd spring-boot:run
```

Visit http://localhost:8080/actuator/health. Expect `{"status":"UP"}` when the app and report database are healthy. The target database is independently verified in step 7.

Use local environment variables or an IDE run configuration; do not add passwords to Git. Binding to 127.0.0.1 intentionally limits the demo to your own computer.

## 6. Project structure and architecture

Create these packages and files progressively (do not create empty classes just to fill the tree).

```text
scancost/
├── database/
│   └── demo-schema.sql
├── docs/
│   ├── architecture.md
│   └── benchmarks.md
├── src/
│   ├── main/
│   │   ├── java/com/scancost/
│   │   │   ├── ScanCostApplication.java
│   │   │   ├── controller/QueryController.java
│   │   │   ├── service/QueryService.java
│   │   │   ├── service/HistoryService.java
│   │   │   ├── analyzer/SqlValidator.java
│   │   │   ├── analyzer/PlanParser.java
│   │   │   ├── analyzer/RecommendationEngine.java
│   │   │   ├── analyzer/TargetDatabaseClient.java
│   │   │   ├── dto/QueryRequest.java
│   │   │   ├── dto/AnalysisResponse.java
│   │   │   ├── dto/PlanNode.java
│   │   │   ├── dto/Finding.java
│   │   │   ├── entity/QueryHistory.java
│   │   │   ├── repository/QueryHistoryRepository.java
│   │   │   └── exception/GlobalExceptionHandler.java
│   │   └── resources/
│   │       ├── application.properties
│   │       └── static/
│   │           ├── index.html
│   │           ├── style.css
│   │           └── script.js
│   └── test/java/com/scancost/
│       ├── analyzer/
│       ├── controller/
│       ├── service/
│       └── integration/
├── .gitignore
├── mvnw
├── mvnw.cmd
├── pom.xml
└── README.md
```

```mermaid
flowchart TD
    UI[HTML CSS JavaScript] --> API[QueryController]
    API --> S[QueryService]
    S --> V[SqlValidator]
    S --> C[TargetDatabaseClient]
    C --> D[(Read-only demo database)]
    C --> P[PlanParser]
    P --> R[RecommendationEngine]
    S --> H[HistoryService]
    H --> J[Spring Data JPA]
    J --> DB[(Reports database)]
```

Use a modular monolith. Constructor injection connects classes; no microservices or separate frontend server needed.

## 7. Implement the backend

### Step 1 — Define request and response models

Create `dto/QueryRequest.java`:

```java
package com.scancost.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record QueryRequest(
    @NotBlank @Size(max = 4000) String sql
) {}
```

Create a `PlanNode` record (choose nullable Double/Long wrappers where fields can be absent):
- nodeType, relationName, schemaName
- startupCost, totalCost, estimatedRows
- actualRows, actualTotalTimeMs, actualLoops (nullable for estimated plans)
- filter, indexName, children (List<PlanNode>)

Create a `Finding` record: code, severity (INFO/WARNING), message, suggestion.

Create an `AnalysisResponse` record: id, mode (ESTIMATE or BENCHMARK), sql, rootPlan, planningTimeMs, executionTimeMs, findings, rawPlan, createdAt. Use `Instant` for timestamps; executionTimeMs must be null for estimate-only analysis. Store plan as a JSON tree or UTF-8 string; choose one representation consistently in the API and UI.

**Done when:** Maven compiles DTOs and invalid input is rejected by @Valid at the controller.

### Step 2 — Build the SQL validator

Create `SqlValidator` with `@Component`. Use:

```java
var statements = CCJSqlParserUtil.parseStatements(sql);
```

Use JSqlParser's parsed statement list and AST; verify the exact 5.3 visitor API in your IDE. Do not decide safety using only startsWith("SELECT"), substring checks or regex.

Implement a deliberately narrow allowlist:
1. Reject blank input and SQL longer than 4,000 characters.
2. Parse the entire input and require exactly one statement.
3. Require a simple SELECT AST. For v1 allow only plain columns, integer/decimal/string literals, comparisons, boolean conditions, ORDER BY, LIMIT, one or two allowed demo tables and simple INNER JOIN on allowed columns.
4. Require all table sources to match `demo.orders` or `demo.customers` (unqualified names may be normalized to that schema). Reject unknown schemas and relation types.
5. Allow only explicitly recognized AST node types and allowed columns, accounting for aliases. Reject every unsupported node. No user-defined functions, arbitrary expressions, system tables, subqueries, CTEs, UNION, SELECT INTO, row locks, parameters, comments or multiple statements in v1. Add built-in aggregates only after testing a specific safe allowlist.
6. Return one validated canonical SQL statement with no trailing statement delimiter. If your parser cannot clearly interpret it, reject it.
7. Throw a custom `InvalidQueryException` with a short user-readable reason.

**Do not rely on the parser alone.** The read-only database role, fixed target, isolation, transaction mode, timeouts and concurrency limits are all required. A SQL prefix filter is not a security boundary. Keep this app local; it is not a public arbitrary-SQL sandbox.

**Done when:** tests accept the sample SELECT and reject DELETE, INSERT, DROP, SELECT INTO, multiple statements, unexpected functions and hidden unsupported structures.

### Step 3 — Implement the target database client

Create `TargetDatabaseClient` with `@Component`. Inject the target URL, user and password using constructor parameters with `@Value` (or a typed configuration properties class). Avoid giving this client the internal JPA database credentials.

For the MVP, open a fresh JDBC connection using DriverManager. Do not register a second DataSource bean unless you intentionally configure both data sources; doing so may change Spring Boot's default data source configuration.

The following is a **method-body sketch**; implement error handling and ensure the validated SQL originates only from Step 2.

```java
String prefix = benchmark
        ? "EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) "
        : "EXPLAIN (FORMAT JSON) ";

try (Connection conn = DriverManager.getConnection(url, username, password)) {
    conn.setReadOnly(true);
    conn.setAutoCommit(false);
    try {
        try (Statement setup = conn.createStatement()) {
            setup.execute("SET TRANSACTION READ ONLY");
            setup.execute("SET LOCAL statement_timeout = '5s'");
            setup.execute("SET LOCAL lock_timeout = '1s'");
            setup.execute("SET LOCAL search_path = demo, pg_catalog");
        }
        try (Statement stmt = conn.createStatement()) {
            stmt.setQueryTimeout(5);
            try (ResultSet rs = stmt.executeQuery(prefix + validatedSql)) {
                if (!rs.next()) {
                    throw new IllegalStateException("No execution plan returned");
                }
                return rs.getString(1);
            }
        }
    } finally {
        conn.rollback();
    }
}
```

Imports are from `java.sql`. Also set a bounded JDBC connection/socket timeout and a small concurrency limit (e.g., a two-permit Semaphore with tryAcquire and finally-release); return HTTP 429 when busy. Map query timeouts to a clear error and do not leak credentials or full database exception text.

**Important:** EXPLAIN without ANALYZE returns estimates. EXPLAIN ANALYZE runs the statement. Only benchmark supported read-only queries on the isolated demo. Never concatenate SQL before it passes strict AST validation; placeholders cannot parameterize an entire SQL statement.

**Done when:** the sample SELECT returns JSON, the reader cannot modify data, and resource cleanup works after exceptions.

### Step 4 — Parse PostgreSQL execution plans

Create `PlanParser` with `@Component` and inject Jackson's ObjectMapper.

Illustrative JSON shape:

```json
[
  {
    "Plan": {
      "Node Type": "Seq Scan",
      "Relation Name": "orders",
      "Startup Cost": 0.0,
      "Total Cost": 1000.0,
      "Plan Rows": 50,
      "Filter": "(customer_id = 105)"
    }
  }
]
```

Steps:
1. Parse raw JSON with `objectMapper.readTree(rawJson)`.
2. Access the first array element and its `Plan` object.
3. Recursively traverse each element in the nested `Plans` array.
4. Map PostgreSQL fields to PlanNode, preserving null when an actual metric is not present.
5. Extract top-level `Planning Time` and `Execution Time` if supplied. Do not treat missing data as zero.
6. Return both the parsed view and raw plan for debugging.

Planner costs are arbitrary units, **not milliseconds**. Actual per-node times and rows can be per-loop averages; do not sum every node's time as total runtime. Distinguish PostgreSQL execution time from HTTP response latency.

**Done when:** parser tests cover sequential scans, nested joins, index scans, missing fields and invalid JSON.

### Step 5 — Write the recommendation engine

Create `RecommendationEngine` with `@Component`. Start with a small, explainable rule engine.

| Rule ID | Evidence | Recommendation |
| --- | --- | --- |
| SELECT_STAR | AST projection includes * | Select only needed columns when practical. |
| SEQ_SCAN | Seq Scan plan node and a filter | Consider selectivity, data volume and existing indexes; a scan may be optimal. |
| INDEX_CANDIDATE | Simple equality filter on a large demo table and no suitable observed index | Investigate an index; benchmark write and storage costs too. |
| ROW_ESTIMATE | Actual/estimated rows differ substantially during benchmark | Check statistics and data distribution; consider ANALYZE. |
| HIGH_WORK | Large actual runtime relative to a documented demo threshold | Inspect the slow plan and benchmark repeatedly. |

For INDEX_CANDIDATE, use JDBC metadata or trusted fixed catalog queries to inspect existing indexes. A sequential scan alone is not proof of a missing index. Do not automatically create indexes, rewrite queries or claim guaranteed speedups.

Avoid an arbitrary 0–100 risk score in v1; show findings with evidence and severity instead.

**Done when:** rules generate useful observations for known fixture plans and avoid flagging a small scan as necessarily bad.

### Step 6 — Save history using JPA

Create `entity/QueryHistory.java` using:
- `@Entity` and `@Table(name = "query_history")`
- `@Id @GeneratedValue(strategy = GenerationType.IDENTITY)` for Long id
- SQL text (TEXT), mode, rawPlan (TEXT), findings JSON (TEXT), optional planningTimeMs/executionTimeMs, createdAt (Instant)
- a public or protected no-argument constructor
- getters/setters or appropriate constructors
- `@PrePersist` to set createdAt

Example repository:

```java
package com.scancost.repository;

import com.scancost.entity.QueryHistory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QueryHistoryRepository
        extends JpaRepository<QueryHistory, Long> {
}
```

Use a separate `HistoryService` (`@Service`) to persist and retrieve reports. Use `@Transactional` for report writes where needed, not to wrap the external target query in the reports transaction. History lists should use pagination and sort by createdAt descending. Return DTOs instead of exposing JPA entities directly.

Store only synthetic demo queries. In a future real deployment, SQL literals can contain sensitive data; add opt-in history, redaction, retention and access controls first.

**Done when:** reports survive an application restart and delete works only on the report database.

### Step 7 — Connect the workflow in QueryService

Create `@Service QueryService` using single-constructor injection with final dependencies.

For analyze/benchmark:
1. Validate the request and canonicalize SQL.
2. Acquire a bounded concurrency permit.
3. Fetch the execution plan from TargetDatabaseClient.
4. Parse the plan.
5. Generate findings.
6. Persist successful analysis via HistoryService.
7. Map to AnalysisResponse and return.
8. Release the permit in finally.

On error, stop, return an appropriate response and do not store a successful analysis record. Never trust frontend validation only.

### Step 8 — Create REST endpoints

Create `@RestController @RequestMapping("/api/queries") QueryController`.

| HTTP | Endpoint | Result |
| --- | --- | --- |
| POST | /api/queries/analyze | 200 estimated plan + findings + saved ID |
| POST | /api/queries/benchmark | 200 actual plan and execution time + saved ID |
| GET | /api/queries/history?page=0&size=10 | 200 paginated history summaries |
| GET | /api/queries/{id} | 200 full saved report; 404 if missing |
| GET | /api/queries/{id}/export | 200 JSON attachment |
| DELETE | /api/queries/{id} | 204; 404 if missing |

Limit page size to 50. For export use `Content-Disposition: attachment; filename="scancost-report-ID.json"`.

Sample controller method:

```java
@PostMapping("/analyze")
public AnalysisResponse analyze(@Valid @RequestBody QueryRequest request) {
    return queryService.analyze(request);
}
```

Request example:

```json
{"sql":"SELECT id, amount FROM demo.orders WHERE customer_id = 105"}
```

Response example (illustrative, abbreviated values, not a measured result):

```json
{
  "id": 1,
  "mode": "ESTIMATE",
  "executionTimeMs": null,
  "rootPlan": {
    "nodeType": "Seq Scan",
    "relationName": "orders",
    "estimatedRows": 50,
    "children": []
  },
  "findings": [
    {"code":"SEQ_SCAN","severity":"INFO","message":"Filtered sequential scan observed"}
  ]
}
```

### Step 9 — Handle exceptions

Use `@RestControllerAdvice` and `@ExceptionHandler` in GlobalExceptionHandler.

| Problem | HTTP status |
| --- | --- |
| Invalid request or unsupported SQL | 400 |
| Database rejects supported query (e.g. missing column) | 422 |
| History ID missing | 404 |
| Analyzer busy | 429 |
| Target database unavailable | 503 |
| Query timeout | 504 |
| Unexpected error | 500 |

Use a consistent body such as `{"code":"INVALID_QUERY","message":"Only supported SELECT queries are allowed"}`. Keep detailed SQL exceptions in local development logs only if they contain no secrets or sensitive user input.

### Spring annotations to learn while implementing

| Class | Annotations |
| --- | --- |
| Main application | @SpringBootApplication |
| QueryController | @RestController, @RequestMapping, @PostMapping, @GetMapping, @DeleteMapping, @PathVariable, @RequestParam, @RequestBody, @Valid |
| QueryRequest | @NotBlank, @Size |
| QueryService, HistoryService | @Service, @Transactional (report persistence where needed) |
| Validator, parser, database client, rules | @Component, @Value |
| QueryHistory | @Entity, @Table, @Id, @GeneratedValue, @Column, @PrePersist |
| Exception handler | @RestControllerAdvice, @ExceptionHandler |
| Tests | @Test, @ParameterizedTest, @WebMvcTest, @SpringBootTest |

A single constructor needs no @Autowired. A Spring Data repository interface does not need an explicit @Repository annotation.

## 8. Implement the frontend

Put the files in `src/main/resources/static/`. Spring Boot serves them directly; there is no separate React app or CORS configuration.

### Layout

- Header: ScanCost + local demo database status.
- SQL editor (textarea) with a sample query.
- Analyze and Benchmark buttons (benchmark explains actual execution on synthetic data).
- Summary cards: plan cost, estimated rows, execution time when available.
- Execution-plan tree, expandable raw JSON, findings list.
- History table with timestamp, mode, measured time, view, export and delete.
- Loading/error state and empty history state.

### Implementation steps

1. Create semantic HTML labels and form elements, a result container, plan tree and history region.
2. Style the dashboard using CSS grid/flex, responsive widths and accessible contrast.
3. In script.js add a click handler that sends the query to the server.
4. Disable buttons while their request is pending. Render result or display error.
5. Render plan nodes recursively as nested lists; use textContent, not innerHTML with user-controlled values.
6. Format nullable execution time as "Not measured". Label cost as estimated cost units.
7. Add history fetch, pagination, details and confirmed deletion.
8. Implement export by navigating to the returned ID's export endpoint.
9. Keyboard-test the form and test at mobile width.

Sample fetch flow:

```javascript
async function requestAnalysis(sql, benchmark = false) {
  const endpoint = benchmark ? "benchmark" : "analyze";
  const response = await fetch("/api/queries/" + endpoint, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ sql })
  });
  const result = await response.json();
  if (!response.ok) throw new Error(result.message || "Analysis failed");
  return result;
}
```

Never embed user SQL, error messages or JSON in HTML strings. Use DOM text nodes. Keep the server local; authentication, CSRF protection and access control are future prerequisites before hosting an interactive version.

**Done when:** a user can analyze a query, understand the findings and revisit its report without using Postman.

## 9. Testing and benchmarking

### 9.1 Automated tests

Write tests as you implement each class, not only at the end.

| Test class | Use | Cases |
| --- | --- | --- |
| SqlValidatorTest | JUnit, parameterized tests | Valid reads; malformed SQL; unsupported AST; multi-statement; functions; tables outside allowlist |
| PlanParserTest | JUnit | Fixed JSON fixtures; nested plan; null metrics; malformed JSON |
| RecommendationEngineTest | JUnit | Each rule; small scans; indexed query; missing metrics |
| QueryServiceTest | Mockito | Valid workflow; rejected input never calls DB; failed execution not saved |
| QueryControllerTest | @WebMvcTest + mock service | Status codes; valid JSON; blank and large requests |
| PostgresIntegrationTest | @SpringBootTest with local test DB | Real plans, read-only privileges, history, errors and timeouts |

Run tests with `.\mvnw.cmd test`. If using the automatically generated context-load test, set the required environment variables and start PostgreSQL first. A repeatable test suite should use separate disposable report data; never point tests at production. For CI, set up a PostgreSQL service and run the same setup scripts with test-only credentials, or add Testcontainers in a later iteration.

### 9.2 SQL test matrix

Use these cases and document actual results.

| Query / case | Expected |
| --- | --- |
| SELECT id FROM demo.orders WHERE customer_id = 105 | Accept, plan returned |
| SELECT * FROM demo.orders LIMIT 10 | Accept, projection finding |
| SELECT id FROM demo.orders ORDER BY id LIMIT 10 | Accept, plan depends on planner |
| SELECT o.id, c.name FROM demo.orders o INNER JOIN demo.customers c ON o.customer_id = c.id WHERE c.id = 105 | Accept once simple JOIN support implemented |
| SELECT FROM | Reject syntax |
| SELECT id FROM demo.orders; DELETE FROM demo.orders | Reject multiple statements |
| DELETE FROM demo.orders | Reject |
| SELECT id INTO copied FROM demo.orders | Reject |
| SELECT * FROM pg_catalog.pg_user | Reject table |
| SELECT pg_sleep(10) | Reject function |
| WITH t AS (SELECT id FROM demo.orders) SELECT * FROM t | Reject unsupported CTE |
| SELECT id FROM demo.orders FOR UPDATE | Reject locking query |
| Blank or oversized SQL | Reject validation |
| Database stopped during request | Return a controlled error |
| Report ID not found | Return 404 |
| Two or more long-running requests | Enforce concurrency cap |
| Timeout fixture (trusted test-only DB code) | Cancel with controlled error; connection closed |

Also independently verify reader privileges using psql in the isolated demo. The role must not be able to insert, drop, modify or create tables. Test the frontend against HTML-like query strings and errors to verify text-only rendering.

### 9.3 Run a real before/after experiment

**Baseline:** use the analyzer's Benchmark button to run this query five times (discard one warm-up run):

```sql
SELECT id, amount FROM demo.orders WHERE customer_id = 105;
```

Record the plan type, median and range of the five PostgreSQL execution times. Do not invent results.

As the local admin, explicitly connected to `scancost_demo`, create an index manually:

```sql
CREATE INDEX idx_orders_customer_id
ON demo.orders(customer_id);
ANALYZE demo.orders;
```

Repeat the same query with equivalent data, machine load, warm-up and repetitions. PostgreSQL may choose a bitmap scan, index scan or another plan. Report the actual result even if there is no improvement.

Calculate if baseline is nonzero:

- Speedup = baseline median / after median (when after median > 0)
- Improvement % = (baseline median - after median) / baseline median × 100

Save results in `docs/benchmarks.md`:

| Metric | Before index | After index |
| --- | --- | --- |
| Number of rows | Record | Record |
| Plan node types | Measured | Measured |
| Median runtime (ms) | Measured | Measured |
| Min/max runtime (ms) | Measured | Measured |
| Index storage/write tradeoff | Explain | Explain |

For another baseline experiment, the admin can drop that specific index from the disposable demo database. Never automate this with user-supplied SQL. Confirm the database name before admin changes. Run at least 10 valid query cases; aim for 30 if time allows. Describe machine specs, data size, cache/warm-up method and PostgreSQL version.

## 10. Run, debug and release

### Local execution

Start PostgreSQL, set both environment variables and run:

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

Open http://localhost:8080/ and http://localhost:8080/actuator/health.

Test HTTP directly in PowerShell:

```powershell
$body = @{ sql = "SELECT id, amount FROM demo.orders WHERE customer_id = 105" } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/queries/analyze -ContentType "application/json" -Body $body
Invoke-RestMethod -Method Get -Uri "http://localhost:8080/api/queries/history?page=0&size=10"
```

Package the JAR using `.\mvnw.cmd clean package`, then run `java -jar target/scancost-0.0.1-SNAPSHOT.jar` (replace with the actual generated filename if different).

### Troubleshooting

| Error | Check |
| --- | --- |
| Java version mismatch | JAVA_HOME, IDE project SDK and wrapper Java version |
| Password authentication failed | Correct role/password; env variables set in launch session |
| Connection refused | PostgreSQL service is running; correct host and port |
| Relation does not exist | Correct database and demo schema; seed script executed |
| Permission denied | Reader SELECT and schema USAGE; do not switch to admin |
| Port 8080 already in use | Stop conflicting dev app or change server.port |
| 400 on SQL | Inspect supported AST subset; unsupported syntax is intentionally rejected |
| Slow query/timeout | Reduce dataset or workload; do not remove timeout protections |
| Empty history | Check report database and HistoryService persistence |
| Compilation error in parser | Confirm JSqlParser 5.3 API and imports; read its matching docs |

### GitHub and portfolio

Ensure .gitignore contains `target/`, `.idea/`, `*.iml`, `.env`, local secret configuration files and logs. Do not commit passwords, real data or full production queries.

```powershell
git init
git add .
git commit -m "Initialize ScanCost project and development documentation"
git branch -M main
```

Create a new empty GitHub repository named `scancost` (verify name availability as required; this is a working name, not trademark clearance). Use its supplied remote URL:

```powershell
git remote add origin https://github.com/YOUR_USERNAME/scancost.git
git push -u origin main
```

Make small commits for each completed feature. Add:
- Architecture diagram and setup instructions.
- Screenshot of the actual dashboard.
- Verified test outcomes and measured benchmark results.
- Known limitations and a list of supported SQL.
- A license of your choosing if you want to publish open source.
- A 2–3 minute screen recording: run baseline, show plan, add index manually, compare, show rejected unsafe query.
- A release tag such as `v0.1.0` once the MVP works.

Do not publicly host an unauthenticated arbitrary-SQL executor. For interview demonstrations, use local screen sharing or a recorded demo. If hosting a preview, make it non-executing or restrict it to fixed, pre-approved sample queries; do a separate security review for live multi-user execution.

## 11. 30-day development checklist

Estimated time: **5–6 hours per day**, roughly 150–180 hours including learning. This is an ambitious beginner MVP; if behind schedule, prioritize safe estimate-only analysis and one benchmark over dashboard polish.

| Day | Work to complete | Checkpoint |
| --- | --- | --- |
| 1 | Install JDK, IDE, Git, PostgreSQL | Tools verified |
| 2 | Review Java classes, interfaces, constructors | Small Java exercise |
| 3 | Collections, exceptions, records, JSON | Java exercises |
| 4 | Review SQL SELECT, WHERE, JOIN, indexes | Sample SQL run |
| 5 | Practice EXPLAIN vs EXPLAIN ANALYZE | Explain cost vs time |
| 6 | Generate Spring Boot project, Maven dependencies | Build resolves |
| 7 | Create roles, databases, seed demo | Permissions verified |
| 8 | Add properties, environment variables, health check | App starts |
| 9 | DTOs, basic controller and validation | Request/response works |
| 10 | Study JSqlParser AST and statement lists | Parser exercise |
| 11 | Enforce allowlisted SELECT, tables and columns | Validator tests |
| 12 | Handle unsupported expressions and statements | Rejection tests |
| 13 | JDBC target client and transactions | Estimated plan JSON |
| 14 | Timeouts, cleanup and concurrency limit | Failure tests |
| 15 | Parse JSON, recursive tree | Parser tests |
| 16 | Add first recommendation rules | Findings tests |
| 17 | Add metadata/index inspection | Verified index observations |
| 18 | Create JPA entity and repository | Report saved |
| 19 | Implement history/report service | Persistence verified |
| 20 | Finish controller and exception mapping | REST endpoints tested |
| 21 | Implement HTML/CSS dashboard | Page renders |
| 22 | Fetch API, render plan and findings | Analyze from browser |
| 23 | Add history and JSON export | UI flow complete |
| 24 | Add controlled benchmark mode | Actual execution metrics |
| 25 | Run before/after index experiment | Results recorded |
| 26 | Integration and security regression tests | No unsafe query accepted in tested subset |
| 27 | Fix bugs, test UI errors and accessibility | Acceptance checklist reviewed |
| 28 | Clean build, document setup, architecture | Fresh setup reproduced |
| 29 | Publish GitHub repo, screenshots, benchmark docs | Portfolio ready |
| 30 | Record demo, practice interview and tag release | v0.1.0 if verified |

Daily routine: 1 hour learn a specific concept, 3–4 hours implement, 1 hour test and write notes/commits. Apply for jobs alongside the build.

## 12. Interview preparation

Be able to answer in your own words:

1. What business problem does ScanCost solve?
2. Why Java/Spring Boot, PostgreSQL and a modular monolith?
3. What is the difference between JDBC and JPA in this application?
4. What is an execution plan, sequential scan and index scan?
5. Why is planner cost not measured in milliseconds?
6. Why is EXPLAIN ANALYZE different from EXPLAIN?
7. How do you validate SQL, isolate the target and enforce read-only privileges?
8. Why do sequential scans sometimes outperform index scans?
9. How did you measure improvement fairly? What were your real results?
10. How does recursive plan parsing work?
11. How do you handle database failures and prevent connection leaks?
12. What would be required before using this with a real business database?
13. What limitations or false positives exist in your current rules?
14. How would you support MySQL, multiple teams or background jobs later?

### Resume entry (use only after implementing the stated features)

**ScanCost — SQL Query Performance Analyzer | Java, Spring Boot, PostgreSQL**

- Developed a tool to validate supported SQL queries, inspect PostgreSQL execution plans and identify potential query performance bottlenecks.
- Implemented read-only query analysis, REST APIs, a plan visualization dashboard and persistent analysis history.
- Benchmarked query performance using synthetic datasets and documented reproducible before/after index experiments.

Add specific metrics only after measuring them.

### Future improvements

Once v1 is complete: stronger AST coverage, Testcontainers, Flyway, robust execution sandbox, user authentication, redacted history, API documentation, MySQL support, benchmark scheduling and integration with SchemaGuard. Do not add these until the first working version is ready.

## Official references

- [Spring Initializr](https://start.spring.io/)
- [Spring Boot 3.5 system requirements](https://docs.spring.io/spring-boot/3.5/system-requirements.html)
- [Spring Boot installation and Maven](https://docs.spring.io/spring-boot/3.5/installing.html)
- [Spring Data JPA reference](https://docs.spring.io/spring-data/jpa/reference/)
- [PostgreSQL 17 EXPLAIN](https://www.postgresql.org/docs/17/sql-explain.html)
- [PostgreSQL 17 indexes](https://www.postgresql.org/docs/17/indexes.html)
- [PostgreSQL 17 transaction characteristics](https://www.postgresql.org/docs/17/sql-set-transaction.html)
- [JSqlParser repository and examples](https://github.com/JSQLParser/JSqlParser)
- [JSqlParser 5.3 Javadoc](https://javadoc.io/doc/com.github.jsqlparser/jsqlparser/5.3/index.html)
- [JUnit documentation](https://junit.org/junit5/docs/current/user-guide/)

---

Build one feature at a time. A small tool you can explain, test and demonstrate is more valuable than a complicated application you cannot understand.
