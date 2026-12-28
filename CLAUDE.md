# CLAUDE.md

Guidance for Claude Code when working in this repository.

## Project

Expense Management & Approval System: a Spring Boot REST API where employees submit expenses and managers approve or reject them. MongoDB storage, JWT authentication, roles EMPLOYEE / MANAGER / ADMIN.

- Requirements: the brief, `Expense-Management-Assignment 1.md`. Every requirement is done, so it was removed; it is in git history (last version at commit `7884e51`). Its learning outcomes are kept in `docs/LEARNING_OUTCOMES.md`.
- Extra detail and gap decisions: `docs/Expense-Management-System-Visual-Guide.pdf`
- Build plan: every step is done. It is in git history as `DEVELOPMENT_PLAN.md` (last version at commit `b83e105`). The decisions made while building are kept in "Business rules" below; follow them.

This is the owner's final assignment for learning Java and Spring Boot. Build it like a real production app, but keep it simple: no over-engineering.

## How we work

1. Work on one small task at a time, and start it only when the owner asks. A bigger change is split into tasks first.
2. After each task, summarize what changed and why, in simple terms. The owner is a backend beginner: explain concepts plainly and briefly.
3. Write tests in the same task as the feature, and check the change on the running app. Then say how the owner can check it by hand (Postman, Swagger UI or DataGrip).
4. Never commit or push until the owner says so. After each task, the owner reviews it; once approved, commit and push that task before starting the next one. Commit messages: a short summary of the change, e.g. "Add a receipt download endpoint".
5. A new or changed endpoint also updates the README endpoint table, its Swagger summary (`@Operation`) and the Postman collection.
6. When asked to "add this as a comment", put the explanation into the code as a comment.

## Tech stack (newer than the PDF guide, which targets Java 21 / Boot 3)

- Java 25, Spring Boot 4.2, Spring Security 7, Spring Data MongoDB 5, Jackson 3, jjwt 0.13, springdoc-openapi 3.3 (Swagger UI), Lombok, Maven wrapper
- MongoDB 8 via Docker Compose: `docker compose up -d` (container `expense-mongo`, `127.0.0.1:27017`)
- Boot 4 differences that matter:
  - MongoDB connection property is `spring.mongodb.uri` (not `spring.data.mongodb.uri`)
  - Jackson 3 (`tools.jackson`) already writes `Instant` as ISO-8601; annotations stay in `com.fasterxml.jackson.annotation`
  - Test starters are per feature, e.g. `spring-boot-starter-webmvc-test`; `@WebMvcTest` is in `org.springframework.boot.webmvc.test.autoconfigure`; use `@MockitoBean`
  - Lombok needs `annotationProcessorPaths` in `pom.xml` (Java 23+)
- Check library versions when adding a dependency; prefer versions managed by Spring Boot.

## Code conventions

- Package root `com.salik.expensemanagement`: `controller`, `service`, `repository`, `model`, `dto/request`, `dto/response`, `mapper`, `security`, `exception`, `config`, `util`
- Constructor injection only (`private final` fields + Lombok `@RequiredArgsConstructor`); never `@Autowired` on fields (fine in tests)
- DTOs are Java records; models use Lombok `@Getter`/`@Setter`/constructors (no `@Data`)
- Controllers are thin and never touch repositories; business rules live in services
- All dates are `Instant` (UTC); money is `BigDecimal` stored as `DECIMAL128`
- Errors: throw the custom exceptions in `exception/`; `GlobalExceptionHandler` turns them into JSON
- Logging with `@Slf4j` and `{}` placeholders; log ids, never passwords, tokens or emails
- Comments state a rule in plain words; no references to old plan decision numbers like "D10"

## Business rules (decided while building; keep them)

- **Registration** always creates an `EMPLOYEE`; a `role` in the request is ignored. Only an admin creates managers and admins (`POST /api/admin/users`); the first admin is seeded on the `dev` profile.
- **Expense status:** `PENDING` → `APPROVED`, `REJECTED` (reason required) or `CANCELLED` (by its owner). After that it never changes; trying → `409`.
- **Own expenses:** only the owner edits or cancels, and only while `PENDING`. An employee sees only their own (someone else's → `403`; search is limited to their own).
- **Reviewing:** any manager or admin may review any employee's expense (no teams), but never their own (`403`). Two reviewers at once → `409` (`@Version` optimistic locking).
- **Deleting an expense:** admin only, any status, for good (`204`). Employees cancel instead.
- **Users:** deactivate (`active=false`, can't log in, history kept) or delete. Delete → `409` if the user has expense history. The last active admin can't be demoted, deactivated or deleted (`409`).
- **Emails** are trimmed and lower-cased before saving and before lookup; a duplicate → `409`.
- **Login:** the same `401` message for an unknown email and a wrong password.
- **Tokens:** a JWT access token plus a refresh token (stored as a hash, single use, replaced on every refresh). Logout revokes the refresh token and blocks the access token until it expires. Every request reloads the user from the database, so role changes and deactivation work at once.
- **Monthly report:** by `expenseDate`, UTC month `[1st 00:00, next 1st 00:00)`, `CANCELLED` left out. The background version: `POST …/generate` → `202` with a job id, then poll `GET /api/reports/jobs/{id}`.
- **Lists:** `?page=0&size=20&sort=field,dir`; 20 by default, at most 100; the answer is `{content, page, size, totalElements, totalPages}`.
- **Swagger UI** (`/swagger-ui.html`) and `/v3/api-docs` are public: they only list the endpoints.
- **Left out on purpose:** "request more information", receipt uploads, teams, and Testcontainers (tests use mocks, no database).

## Writing docs

For the README, `docs/` and any other text written for people (not code comments):

- Short sentences; tables and lists, not long paragraphs
- Explain each technical word in a few plain words the first time it appears
- Commands are copy-paste-ready, for Git Bash and PowerShell where they differ
- No section longer than one screen
- Check every fact (versions, ports, commands) against the code before writing it
- `README.md` is the quick "what it is and how to use it" page; longer explanations go in `docs/`, each linked from the README
- README layout: big numbered `#` group headings (e.g. `# 2. Setup and running`, shown big and underlined), with `##` sections under them; a new section goes under the group it belongs to

## Commands

- Build and test: `./mvnw clean verify` (tests use mocks, no database needed)
- Run: `./mvnw spring-boot:run` (dev profile, port 8080, database `expense_dev`); needs the `JWT_SECRET` environment variable (Base64, 32+ bytes). The test profile has a fixed fake secret.
- Test profile in PowerShell needs quotes: `.\mvnw spring-boot:run "-Dspring-boot.run.profiles=test"` (port 8081, database `expense_test`)
- For manual checks by Claude: run the jar with `--spring.profiles.active=test --server.port=8091` so the owner's dev data and running app are untouched, then delete the trial data from `expense_test`
