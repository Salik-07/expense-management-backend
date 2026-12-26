# CLAUDE.md

Guidance for Claude Code when working in this repository.

## Project

Expense Management & Approval System: a Spring Boot REST API where employees submit expenses and managers approve or reject them. MongoDB storage, JWT authentication, roles EMPLOYEE / MANAGER / ADMIN.

- Requirements: `Expense-Management-Assignment 1.md` (the brief)
- Extra detail and gap decisions: `Expense-Management-System-Visual-Guide.pdf` (local only, not in git)
- Build plan and progress: `DEVELOPMENT_PLAN.md`. Decisions D1–D19 there are final; follow them.

This is the owner's final assignment for learning Java and Spring Boot. Build it like a real production app, but keep it simple: no over-engineering.

## How we work

1. Work one step of `DEVELOPMENT_PLAN.md` at a time, and one task (bullet) at a time when asked ("start task 2 of step 3.1").
2. After each task, summarize what changed and why, in simple terms. The owner is a backend beginner: explain concepts plainly and briefly.
3. Tests are written in the same step as the feature. Each step also has a "Manual check" line.
4. Never commit or push until the owner says so. After each task, the owner reviews it; once approved, commit and push that task before starting the next one. Commit messages: "Step X.Y task N: <summary>" for a task, "Step X.Y: <summary>" for the commit that completes a step.
5. When a step is committed, mark it `[x]` and wrap its heading and bullets in `~~...~~` in `DEVELOPMENT_PLAN.md`, and strike through the requirement lines it covers in `Expense-Management-Assignment 1.md`. Only strike what is really done; ongoing rules (constructor injection, no field injection, controllers never use repositories) are struck in Step 6.1.
6. When asked to "add this as a comment", put the explanation into the code as a comment.

## Tech stack (newer than the PDF guide, which targets Java 21 / Boot 3)

- Java 25, Spring Boot 4.2, Spring Security 7, Spring Data MongoDB 5, Jackson 3, Lombok, Maven wrapper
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
