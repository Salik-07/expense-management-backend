# Development Plan: Expense Management & Approval System

Built from `Expense-Management-Assignment 1.md` (the brief) and `Expense-Management-System-Visual-Guide.pdf` (the guide).

**How we work:** one step at a time. Each step is one small, reviewable change that builds and passes its tests. You review it, ask questions, and then I commit and push. Inside a step, each finished task is also reviewed, committed and pushed before the next task starts. Tests are written in the same step as the feature they cover, not saved for the end. Each step also lists a **Manual check**: what to try by hand (Postman or DataGrip) before approving the commit.

Status: `[ ]` not started · `[~]` in progress · `[x]` done and pushed

**Tracking progress:** when a step is done and pushed, its heading and tasks are marked `[x]` and ~~struck through~~ in this file. The requirements it covers are also ~~struck through~~ in `Expense-Management-Assignment 1.md`, so both files show at a glance what's covered and what's left.

---

## Tech stack (what we actually use)

The guide targets Java 21 + Spring Boot 3.x. Our project is **Java 25 + Spring Boot 4.2**, so a few things differ from the guide's snippets:

| Topic | Guide (Boot 3) | Us (Boot 4) |
|---|---|---|
| Web starter | `spring-boot-starter-web` | `spring-boot-starter-webmvc` (already added) |
| Test starters | one `spring-boot-starter-test` | per-feature test starters, e.g. `spring-boot-starter-webmvc-test`, `spring-boot-starter-security-test` |
| Mocking beans in tests | `@MockBean` / `@MockitoBean` | `@MockitoBean` only |
| Jackson | Jackson 2 (`com.fasterxml.jackson`) | Jackson 3 (`tools.jackson`); the annotations (`@JsonIgnore` etc.) keep their old package |
| MongoDB connection property | `spring.data.mongodb.uri` | moved to `spring.mongodb.uri` (verify in step 1.1) |

Versions: always the latest stable release. Java 25 (latest LTS), Spring Boot 4.2.0; library versions are checked when each one is added.

Libraries we'll add, each in the step that needs it: Spring Data MongoDB, Validation, Lombok, Spring Security, jjwt (JWT library).

Lombok: used for models (`@Getter`/`@Setter`/constructors), `@Slf4j` loggers and `@RequiredArgsConstructor` (still constructor injection). DTOs stay Java records.

MongoDB runs in Docker via Docker Compose (`compose.yaml` in the project root): `docker compose up -d` to start, `docker compose down` to stop.

---

## Decisions (adopted from the guide's §14 "Gaps")

The brief leaves these open. These are the defaults I'll follow unless you say otherwise. They also go into the README's "Design decisions" section.

| # | Topic | Decision |
|---|---|---|
| D1 | Role on public registration | Always `EMPLOYEE`. A `role` field in the request body is ignored, so nobody can register as ADMIN. |
| D2 | Creating managers/admins | Only an ADMIN can, via `POST /api/admin/users`. The first admin is seeded at start-up (dev profile). |
| D3 | Invalid status change (e.g. approve an APPROVED expense) | `409 CONFLICT` everywhere |
| D4 | Employee opens someone else's expense | `403 FORBIDDEN` |
| D5 | "Request More Information" | Optional, Step 7.2. The brief only shows it as one box in its "Suggested API Flow" diagram; its status list and required APIs don't include it, so the details are ours. New status `NEEDS_INFO`. Manager/admin calls `PATCH /api/expenses/{id}/request-info` with a message: `PENDING → NEEDS_INFO`. The owner updates the expense (or uploads a receipt, then updates) and it goes back to `PENDING` for review. The owner may also cancel it. Approve/reject only work on `PENDING`. |
| D6 | "Expense deleted → 204" | Admin-only `DELETE /api/expenses/{id}`. Optional, Step 7.4: the brief lists the 204 status code but defines no delete endpoint. |
| D7 | Which expenses a manager may review | Any employee's (no teams). Listed as a known limitation. |
| D8 | Self-approval | Not allowed → `403` |
| D9 | Monthly report | Grouped by `expenseDate`, CANCELLED excluded, UTC month as `[1st 00:00, next 1st 00:00)`. If Step 7.2 is done, `NEEDS_INFO` counts toward `pendingAmount` (still awaiting a decision), so approved + rejected + pending = total. |
| D10 | Getting the async report result | `report_jobs` collection: `POST …/generate` returns `202` + job id, `GET /api/reports/jobs/{id}` polls |
| D11 | Two managers review at once | `@Version` optimistic locking → `409` |
| D12 | Emails | Trimmed and lower-cased before saving and before lookup |
| D13 | Login failure message | Same `401` message for unknown email and wrong password |
| D14 | Removing users | Both. Deactivate (`active=false`, can't log in, history kept) and hard delete. Hard delete is blocked with `409` if the user has expenses, and the last admin can't be deleted. |
| D15 | Pagination | List endpoints take `?page=0&size=20&sort=field,dir` (Spring `Pageable`). Response: `{content, page, size, totalElements, totalPages}`. Default size 20, max 100. |
| D16 | Logout & refresh tokens | Login also returns a refresh token, stored hashed in a `refresh_tokens` collection. `POST /api/auth/refresh` swaps it for a new access + refresh token (rotation). `POST /api/auth/logout` revokes the refresh token and blocks the current access token until it expires (its id is kept in a `revoked_tokens` collection that MongoDB cleans up automatically). |
| D17 | Swagger UI (optional) | springdoc-openapi at `/swagger-ui.html`, with an "Authorize" button for the Bearer token. Complements the Postman collection. Optional: done at the end only if time allows (Step 7.1). |
| D18 | Receipt uploads | One receipt per expense, stored in MongoDB GridFS (no extra storage service). PDF/JPEG/PNG, max 5 MB. The owner uploads while the expense is PENDING; owner, managers and admins can download. Optional, Step 7.3. |
| D19 | Out of scope | Testcontainers. Tests use JUnit + Mockito and need no running database. |

---

## Phase 1: Foundation

### [x] ~~Step 1.1: MongoDB + profiles~~
- ~~Add `spring-boot-starter-data-mongodb` and `spring-boot-starter-validation`~~
- ~~Start MongoDB in Docker and confirm the app connects (`compose.yaml`, started with `docker compose up -d`)~~
- ~~`application.properties` (shared): app name, `spring.profiles.active=dev`, `auto-index-creation=true`~~
- ~~`application-dev.properties`: port 8080, DB `expense_dev`, DEBUG logs for our package, JWT expiry 3600~~
- ~~`application-test.properties`: port 8081, DB `expense_test`, WARN logs, JWT expiry 300~~
- ~~Remove the generated `contextLoads` test (it would need a running DB), so `./mvnw test` passes without MongoDB~~

### [x] ~~Step 1.2: Enums and models~~
- ~~Add Lombok (with its annotation processor setup in `pom.xml`)~~
- ~~Enums: `Role`, `ExpenseCategory`, `ExpenseStatus`~~
- ~~`User` document: id, name, email (unique index), password (hash), role, active, createdAt (`Instant`)~~
- ~~`Expense` document: all brief fields, `BigDecimal amount` stored as `DECIMAL128`, `Instant` dates, indexes, `@Version`~~
- ~~Check in MongoDB that the indexes are created~~

### [x] ~~Step 1.3: Repositories~~
- ~~`UserRepository`: `findByEmail`, `existsByEmail`~~
- ~~`ExpenseRepository`: the brief's three methods, plus pending queue (oldest first), "my expenses" (newest first) and the month range query~~

---

## Phase 2: Users, login and security

### [x] ~~Step 2.1: Error handling foundation~~
- ~~`ErrorResponse` (timestamp, status, error, message, path)~~
- ~~Custom exceptions: `ResourceNotFoundException`, `DuplicateEmailException`, `InvalidStatusTransitionException`, `InvalidDateRangeException`~~
- ~~`GlobalExceptionHandler` (`@RestControllerAdvice`): validation field map (400), bad JSON / bad parameter (400), 404, 409, catch-all 500 (logged, generic message)~~
- ~~Tests: exception → status + JSON shape~~
- ~~Manual check: run `GlobalExceptionHandlerTest` (13 green); unknown URL, e.g. `GET /api/does-not-exist` → 404 in our JSON shape~~

### [x] ~~Step 2.2: Registration~~
- ~~Add `spring-boot-starter-security`. Temporary `SecurityConfig`: BCrypt `PasswordEncoder`, stateless, `/api/auth/**` public~~
- ~~DTOs: `RegisterRequest` (validated), `UserResponse` (no password). `UserMapper`~~
- ~~`UserService.register`: normalize email, check duplicate (409), hash password, role = EMPLOYEE, `createdAt = Instant.now()`, log userId~~
- ~~`AuthController`: `POST /api/auth/register` → 201~~
- ~~Tests: successful registration, duplicate email (service + controller)~~
- ~~Manual check: register → 201 without a password in the response, user visible in DataGrip with a BCrypt hash (`$2a$...`); blank name / bad email → 400 field map; same email twice (any letter case) → 409; broken JSON → 400~~

### [x] ~~Step 2.3: Login + JWT generation~~
- ~~Add jjwt. `JwtService`: generate and parse token (claims: sub=email, userId, role, iat, exp), secret + expiry from properties~~
- ~~`CustomUserDetails` + `CustomUserDetailsService` (inactive user can't log in), `AuthenticationManager` bean~~
- ~~`POST /api/auth/login` → `{token, tokenType, expiresIn}`. Bad credentials → 401~~
- ~~JWT secret: env variable `JWT_SECRET` in dev, fixed fake value in test~~
- ~~Tests: successful login, invalid login~~
- ~~Manual check: login with the registered user → token; wrong password and unknown email → same 401 message; paste the token into jwt.io to see its claims (no password inside)~~

### [x] ~~Step 2.4: Protecting endpoints~~
- ~~`JwtAuthenticationFilter`: read `Bearer` header, validate, put user in the security context. Never log the token~~
- ~~`SecurityConfig` URL rules per role (the permission matrix in guide §5.5), `/error` permitted~~
- ~~`RestAuthenticationEntryPoint` (401 JSON) and `RestAccessDeniedHandler` (403 JSON)~~
- ~~Tests: no token → 401, wrong role → 403~~
- ~~Manual check: protected endpoint without a token → 401 JSON; with a garbage or expired token → 401; employee token on a manager-only URL → 403 JSON~~

### [x] ~~Step 2.5: Dev seed data~~
- ~~`DataSeeder` (`@Profile("dev")`, only on an empty DB): admin, manager, employee accounts (guide §15.3)~~
- ~~Sample expenses are added to the seeder in step 3.1~~
- ~~Manual check: start with an empty `expense_dev` → three users created and log in as each; restart → no duplicates created~~

### [x] ~~Step 2.6: Refresh tokens and logout~~
- ~~Access token gets a unique id (`jti`) claim~~
- ~~`RefreshToken` document (hashed token, userId, expiresAt, revoked) + repository; login now also returns `refreshToken`~~
- ~~`POST /api/auth/refresh`: valid refresh token → new access + refresh token, old one revoked (rotation); invalid/expired/revoked → 401~~
- ~~`POST /api/auth/logout` (authenticated): revoke the refresh token, add the access token's `jti` to `revoked_tokens` (TTL index removes it after expiry) → 204~~
- ~~`JwtAuthenticationFilter` rejects revoked access tokens~~
- ~~Refresh token lifetime per profile (e.g. 7 days dev, short in test)~~
- ~~Tests: refresh success, reuse of a revoked refresh token → 401, logout then call API → 401~~
- ~~Manual check: refresh → new token pair; reuse the old refresh token → 401; logout, then call an API with the old access token → 401~~

---

## Phase 3: Expenses

### [x] ~~Step 3.1: Create, list mine, get by id~~
- ~~DTOs: `CreateExpenseRequest` (validated: positive amount, max 2 decimals, date not in future), `ExpenseResponse`. `ExpenseMapper`~~
- ~~`POST /api/expenses` → 201 + `Location` header. Status PENDING, submittedBy from the token, createdAt now~~
- ~~Shared `PageResponse` record for paginated lists (D15)~~
- ~~`GET /api/expenses/my` (paginated, newest first), `GET /api/expenses/{id}` (owner, or any manager/admin; else 403; missing → 404)~~
- ~~Seed sample expenses~~
- ~~Tests: expense creation, expense not found, unauthorized access~~
- ~~Manual check: create → 201 with `Location` header and PENDING status; amount 0 / missing category / future date → 400; unknown id → 404; another employee's expense → 403; "my expenses" newest first, `?page=&size=` works~~

### [x] ~~Step 3.2: Update and cancel~~
- ~~`PUT /api/expenses/{id}`: owner only, PENDING only, editable fields only~~
- ~~`PATCH /api/expenses/{id}/cancel`: owner only, PENDING only → CANCELLED~~
- ~~One shared `ensurePending` rule → 409~~
- ~~Tests: invalid status transition, non-owner update → 403~~
- ~~Manual check: update and cancel a pending expense → 200; update or cancel a cancelled one → 409; another employee's → 403~~

### [x] ~~Step 3.3: Review (approve / reject)~~
- ~~`GET /api/expenses/pending` (paginated, oldest first)~~
- ~~`PATCH /api/expenses/{id}/approve`, `PATCH /api/expenses/{id}/reject` (reason required): set reviewedBy, reviewedAt; no self-approval~~
- ~~Concurrent review → 409 (`OptimisticLockingFailureException`)~~
- ~~Logging for approval and rejection~~
- ~~Tests: approval, rejection, approve twice → 409, employee approves → 403~~
- ~~Manual check: pending queue oldest first; approve → reviewedBy/reviewedAt set; approve again → 409; reject without a reason → 400; employee approves → 403; manager approves own expense → 403~~

---

## Phase 4: Search and reports

### [x] ~~Step 4.1: Search and filtering~~
- ~~`GET /api/expenses?status=&category=&from=&to=&minAmount=&maxAmount=`, all optional, combined with AND, paginated~~
- ~~Custom repository fragment using `MongoTemplate` + `Criteria` (dynamic query)~~
- ~~Employees only see their own; managers/admins see all~~
- ~~Validation: bad enum/Instant → 400, `from > to` or `min > max` → 400~~
- ~~Tests: filters combined, employee scoping, invalid ranges~~
- ~~Manual check: each filter alone and combined; employee only sees own; `?status=DONE` → 400; `from` after `to` → 400; `minAmount` > `maxAmount` → 400~~

### [x] ~~Step 4.2: Monthly summary~~
- ~~`DateRangeUtil`: year + month → UTC `Instant` range~~
- ~~`ExpenseSummaryCalculator`: Java Streams for count, totals, per-status amounts, `groupingBy` category~~
- ~~`GET /api/reports/expenses/monthly?year=&month=` (MANAGER/ADMIN), month outside 1–12 → 400~~
- ~~Tests: monthly calculation with known numbers, empty month, invalid month~~
- ~~Manual check: totals match the seed data by hand (approved + rejected + pending = total); empty month → zeros; `month=13` → 400; employee → 403~~

### [x] ~~Step 4.3: Background report (multithreading)~~
- ~~`ReportJob` document + `ReportStatus` enum + `ReportJobRepository`~~
- ~~`AsyncConfig`: `@EnableAsync` + a named thread pool (`report-` threads)~~
- ~~`ReportWorker` (`@Async`, separate bean): RUNNING → COMPLETED/FAILED, logs start, finish and duration~~
- ~~`POST /api/reports/expenses/monthly/generate` → 202 + jobId, `GET /api/reports/jobs/{jobId}` → status/result~~
- ~~Tests: job created and returned immediately, worker success and failure~~
- ~~Manual check: generate → 202 at once; poll the job until COMPLETED; log shows `report-` thread names and the duration~~

---

## Phase 5: Admin features

### [x] ~~Step 5.1: User management~~
- ~~`GET /api/admin/users?role=` (paginated), `GET /api/admin/users/{id}`, `POST /api/admin/users` (any role)~~
- ~~`PATCH /api/admin/users/{id}/role` (can't remove the last admin → 409)~~
- ~~`PATCH /api/admin/users/{id}/status` (deactivate/reactivate; deactivating also revokes their refresh tokens)~~
- ~~`DELETE /api/admin/users/{id}` → 204; user has expenses → 409; last admin → 409; removes their refresh tokens~~
- ~~Tests: create manager, duplicate email, last-admin guard, delete user with expenses → 409~~
- ~~Manual check: create a manager and log in as them; deactivate a user → their login fails with 401; demote or delete the last admin → 409; delete a user with expenses → 409~~

### [x] ~~Step 5.2: System report~~
- ~~`GET /api/reports/system` (ADMIN): users by role, expenses and amounts by status, top categories (Streams)~~
- ~~Tests: calculation~~
- ~~Manual check: numbers match DataGrip counts; manager → 403~~

---

## Phase 6: Finish and deliverables

### [x] ~~Step 6.1: Final review~~
- ~~Logging check: required events logged; no passwords, tokens or emails in logs~~
- ~~Self-check (guide §15.4): no field `@Autowired`, no `LocalDateTime`, no `double` amounts~~
- ~~Call every endpoint with every role and compare with the permission matrix~~
- ~~Fresh-database start: seed data and unique index created automatically~~

### [x] ~~Step 6.2: Postman collection~~
- ~~Folders: Auth, Employee, Manager, Admin, Reports, Negative tests~~
- ~~Login requests save the token automatically; environment file with `baseUrl` and tokens~~

### [ ] Step 6.3: README and docs
- Writing rules: short sentences; tables and lists, not long paragraphs; explain each technical word in a few plain words the first time; copy-paste-ready commands; no section longer than one screen
- README is the quick "what it is and how to use it" page; the longer explanations (task 2) go in `docs/`, linked from the README
- Task 1: README (every heading the brief requires)
  - 6.3.1.1 Project description, Technologies used
  - 6.3.1.2 MongoDB configuration, How to run (`JWT_SECRET`, run command, seeded logins), Available profiles
  - 6.3.1.3 Authentication instructions, Sample login request, Sample protected request
  - 6.3.1.4 API endpoint list: one table (method, URL, who can call it, what it does)
  - 6.3.1.5 How to run tests, Postman collection, Known limitations
- Task 2: Explanations in `docs/`
  - 6.3.2.1 Design decisions: one short "decision → why" table, from the decisions table above
  - 6.3.2.2 How JWT works here: login, token, each request, refresh, logout
  - 6.3.2.3 How role-based authorization works: URL rules + "own expense" checks in the service
- Task 3: Sample configuration (a brief deliverable)
  - 6.3.3.1 `application-example.properties` with placeholder values and one-line comments
- Manual check: a fresh clone can be set up and run by following only the README; every link in it works

## Optional: only if time allows

Not required by the brief. Done after Phase 6, or skipped. The brief's "API endpoint documentation" is covered by the README endpoint list (6.3) and the Postman collection (6.2).

### [ ] Step 7.1: Swagger UI
- Add springdoc-openapi (version compatible with Boot 4)
- OpenAPI config: title/version + Bearer auth scheme ("Authorize" button)
- Permit `/swagger-ui/**` and `/v3/api-docs/**` in `SecurityConfig`
- Short descriptions on the existing endpoints
- Manual check: open `http://localhost:8080/swagger-ui.html`, log in, click Authorize, call a protected endpoint from the page

### [ ] Step 7.2: Request More Information (D5)
- Add `NEEDS_INFO` to `ExpenseStatus`
- Expense gets `infoRequestMessage`, `infoRequestedBy`, `infoRequestedAt` (`Instant`)
- `PATCH /api/expenses/{id}/request-info` (MANAGER/ADMIN, message required): `PENDING → NEEDS_INFO`; no requesting info on your own expense
- Owner `PUT` is allowed in `NEEDS_INFO` and moves it back to `PENDING`; owner cancel is allowed in `NEEDS_INFO`
- Replace the single "PENDING only" check with one clear transition rule per action, so all status rules stay in one place
- Logging for info requests and resubmissions
- Tests: request info, resubmit → PENDING, approve while NEEDS_INFO → 409, employee requests info → 403
- Manual check: request info → NEEDS_INFO with the message; approve it → 409; owner updates → back to PENDING

### [ ] Step 7.3: Receipt uploads (D18)
- Expense gets receipt fields (GridFS file id, file name, content type)
- `POST /api/expenses/{id}/receipt` (multipart): owner only, while PENDING (or NEEDS_INFO, if Step 7.2 is done), PDF/JPEG/PNG, max 5 MB; replacing a receipt deletes the old file
- `GET /api/expenses/{id}/receipt`: download (owner, manager, admin); no receipt → 404
- Upload size limits in `application.properties`; too large / wrong type → 400
- Tests: upload success, wrong type, non-owner → 403, approved expense → 409
- Manual check: upload a PDF → visible in DataGrip (`fs.files`); download it back intact; `.txt` or a file over 5 MB → 400

### [ ] Step 7.4: Admin delete (D6)
- `DELETE /api/expenses/{id}` → 204 (ADMIN only); if Step 7.3 is done, it also deletes the expense's receipt file
- Tests: 204, 404
- Manual check: admin delete → 204; delete again → 404; manager delete → 403

---

## Brief requirement → step

| Requirement | Step |
|---|---|
| Registration, login, JWT, BCrypt, stateless | 2.2–2.4 |
| Role-based authorization | 2.4 (URL rules) + 3.x (ownership in services) |
| Expense create / view / update / cancel | 3.1–3.2 |
| Approve / reject / pending queue | 3.3 |
| Filtering with query parameters | 4.1 |
| Monthly summary with Streams | 4.2 |
| Background report (multithreading) | 4.3 |
| Admin: manage users, all expenses, system reports | 5.1, 5.2, 3.1/4.1 |
| Validation, global exceptions, Jackson `Instant` | 2.1 + every DTO step |
| Profiles (dev/test) | 1.1 |
| Logging | each step, checked in 6.1 |
| Unit tests (JUnit + Mockito, service + controller + exceptions) | each step |
| README, Postman, sample config, sample data | 2.5, 3.1, 6.2, 6.3 |

Extras we decided to add (not required by the brief):

| Extra | Step |
|---|---|
| Refresh tokens + logout (D16) | 2.6 |
| Swagger UI (D17), optional | 7.1 |
| Pagination (D15) | 3.1, 3.3, 4.1, 5.1 |
| Request More Information (D5), optional | 7.2 |
| Receipt uploads (D18), optional | 7.3 |
| Admin expense delete (D6), optional | 7.4 |
| User hard delete (D14) | 5.1 |
