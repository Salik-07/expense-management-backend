# Expense Management & Approval System

A REST API where employees submit their expenses, and managers approve or reject them.

# 1. About the project

## Project description

| Who | What they can do |
|---|---|
| **Employee** | Register, log in, submit an expense, edit or cancel it while it is still pending, see their own expenses |
| **Manager** | See the pending expenses, approve or reject them (never their own), search all expenses, see monthly summaries |
| **Admin** | Everything a manager can do, plus manage users, delete expenses and see a system-wide report |

How an expense moves:

```text
PENDING ──approve──▶ APPROVED
   │ ├────reject───▶ REJECTED   (a reason is required)
   └─────cancel────▶ CANCELLED  (by the employee who submitted it)
```

Once an expense is approved, rejected or cancelled, it can't change again. An admin can still delete it,
for example a duplicate entered by mistake.

Other features:

- **Login with JWT:** after logging in, you get a token (a signed pass) and send it with every request.
- **Search:** filter expenses by status, category, date range and amount, with pages and sorting.
- **Reports:** a monthly summary, also built in the background on request.

## Technologies used

| Technology | Used for |
|---|---|
| Java 25 | The language |
| Spring Boot 4.2 | The application framework: web server, setup, configuration |
| Spring Security 7 | Login and checking who may call which endpoint |
| JWT (jjwt 0.13) | Creating and checking login tokens |
| MongoDB 8 | The database, run with Docker |
| Spring Data MongoDB | Reading and saving data without writing database queries by hand |
| Jackson 3 | Turning JSON into Java objects and back |
| Bean Validation | Checking request data, e.g. "amount must be greater than zero" |
| Lombok | Writing common Java code (getters, constructors) for us |
| JUnit 6 + Mockito 5 | Unit tests |
| Maven (wrapper) | Building and testing: `./mvnw`, no Maven install needed |
| springdoc-openapi 3.3 | The Swagger UI page: every endpoint listed and tried from the browser |
| Postman | A ready-made collection for trying every endpoint |

# 2. Setup and running

## Before you start

You need:

- **JDK 25** (the Java development kit)
- **Docker Desktop**, to run MongoDB

Maven is not needed: the project includes the Maven wrapper (`mvnw`).

## MongoDB configuration

MongoDB runs in Docker, set up in `compose.yaml`:

```bash
docker compose up -d      # start MongoDB (container "expense-mongo")
docker compose ps         # check: it should say "Up"
docker compose down       # stop it (your data is kept)
docker compose down -v    # stop it and delete all data
```

- It listens on `localhost:27017`, reachable only from your own computer.
- The app connects with `spring.mongodb.uri` (one per profile, see below).
- The collections and indexes are created by the app on its first start.
  For example, the unique index on `users.email` means two accounts can't share an email.

## How to run

**1. Start MongoDB:** `docker compose up -d`

**2. Set `JWT_SECRET`.** This is the secret key the app signs its login tokens with.
It must be Base64 text of at least 32 random bytes. Make one and set it in the same terminal:

Git Bash:

```bash
export JWT_SECRET=$(openssl rand -base64 32)
```

PowerShell:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
$env:JWT_SECRET = [Convert]::ToBase64String($b)
```

Keep it secret and never commit it. If you change it, all access tokens made with the old key stop working.

**3. Start the app:**

```bash
./mvnw spring-boot:run       # Git Bash
.\mvnw spring-boot:run       # PowerShell
```

It runs on `http://localhost:8080` with the `dev` profile.

**4. Log in with a ready-made account.** On its first start, the dev profile adds one account per role
and 7 sample expenses (only when the database has no users yet):

| Role | Email | Password |
|---|---|---|
| Admin | `admin@example.com` | `Admin@12345` |
| Manager | `manager@example.com` | `Manager@12345` |
| Employee | `ali@example.com` | `password123` |

These passwords are public, so they exist only in the `dev` profile.

## Available profiles

A profile is a named set of settings. `dev` is used unless you choose another one.

| | `dev` (default) | `test` |
|---|---|---|
| Use it for | Everyday development | Trying things without touching your dev data |
| Port | 8080 | 8081 |
| Database | `expense_dev` | `expense_test` |
| Access token lasts | 1 hour | 5 minutes |
| Refresh token lasts | 7 days | 15 minutes |
| Log level (our code) | DEBUG (detailed) | WARN (warnings and errors only) |
| `JWT_SECRET` needed | Yes | No: it has a fixed fake key, never use it for real |
| Sample accounts | Yes | No: register your own |

Run with the `test` profile:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=test          # Git Bash
.\mvnw spring-boot:run "-Dspring-boot.run.profiles=test"         # PowerShell (quotes needed)
```

The settings live in `src/main/resources/`: `application.properties` (shared),
`application-dev.properties` and `application-test.properties`.

To set up a new environment (e.g. `prod`), copy the sample file `application-example.properties`:
its comments say what to fill in. Real secrets go in environment variables, never in the file.

# 3. Authentication

## Authentication instructions

Almost every endpoint needs you to be logged in. It works like a visitor pass:

1. **Log in** with `POST /api/auth/login`. You get back a `token` (the pass) and a `refreshToken`.
2. **Send the token** with every other request, in this header:
   `Authorization: Bearer <token>`
3. **When it expires** (after 1 hour on `dev`), send the `refreshToken` to `POST /api/auth/refresh`
   to get a new pair, without typing your password again.
4. **Log out** with `POST /api/auth/logout`. Both tokens stop working.

Open to everyone, no token needed: `register`, `login` and `refresh`.
New accounts from `register` are always employees. An admin creates managers and other admins.

| What went wrong | Status |
|---|---|
| No token, or an expired or invalid one | `401 Unauthorized` |
| Logged in, but your role may not do this | `403 Forbidden` |

How the token works inside: [docs/jwt.md](docs/jwt.md).

How roles and permissions are checked: [docs/authorization.md](docs/authorization.md).

## Sample login request

Git Bash:

```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"ali@example.com","password":"password123"}'
```

PowerShell:

```powershell
$login = Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/auth/login" `
  -ContentType "application/json" -Body '{"email":"ali@example.com","password":"password123"}'
$login
```

Response `200 OK`:

```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9.eyJqdGkiOi...",
  "tokenType": "Bearer",
  "expiresIn": 3600,
  "refreshToken": "uj8ga7lM_LRkVxcbzLHBopFLOvw1z_gcSZ2__Pk18Rw"
}
```

`expiresIn` is in seconds. A wrong email or password gives `401` with `"message": "Invalid email or password"`.

## Sample protected request

Get the logged-in employee's own expenses. First save the token from the login, then send it.

Git Bash:

```bash
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"ali@example.com","password":"password123"}' \
  | sed -E 's/.*"token":"([^"]+)".*/\1/')

curl http://localhost:8080/api/expenses/my -H "Authorization: Bearer $TOKEN"
```

PowerShell (after the login above):

```powershell
Invoke-RestMethod -Uri "http://localhost:8080/api/expenses/my" `
  -Headers @{ Authorization = "Bearer $($login.token)" }
```

Response `200 OK`: one page of expenses (shortened here to one expense):

```json
{
  "content": [
    {
      "id": "6b3014cca77ed634fcf1f4e8",
      "title": "Client visit - Islamabad",
      "description": "Return flight for the client meeting",
      "amount": 18500.00,
      "category": "TRAVEL",
      "expenseDate": "2026-12-20T09:30:00Z",
      "status": "PENDING",
      "submittedBy": "6b3014caa77ed634fcf1f4e6",
      "reviewedBy": null,
      "reviewedAt": null,
      "createdAt": "2026-12-26T19:26:04.153Z",
      "rejectionReason": null
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

Without the token, the same request gives `401`:

```json
{
  "timestamp": "2026-12-26T19:26:04.439Z",
  "status": 401,
  "error": "Unauthorized",
  "message": "Authentication required: send a valid token as 'Authorization: Bearer <token>'",
  "path": "/api/expenses/my"
}
```

All dates are in UTC, written like `2026-12-20T09:30:00Z` (ISO-8601; the `Z` means UTC).

# 4. API endpoint list

All URLs start with `http://localhost:8080`. "Own" means only expenses you submitted yourself.

| Method | URL | Who can call it | What it does |
|---|---|---|---|
| **Auth** | | | |
| POST | `/api/auth/register` | Everyone | Create an employee account → `201` |
| POST | `/api/auth/login` | Everyone | Log in, get a token and a refresh token |
| POST | `/api/auth/refresh` | Everyone | Swap a refresh token for a new pair |
| POST | `/api/auth/logout` | Logged in | End this login → `204` |
| **Expenses** | | | |
| POST | `/api/expenses` | Employee | Submit an expense (starts as `PENDING`) → `201` |
| GET | `/api/expenses/my` | Employee | Your own expenses, newest first |
| GET | `/api/expenses/{id}` | All roles (employee: own) | One expense |
| PUT | `/api/expenses/{id}` | Employee (own) | Edit an expense, only while `PENDING` |
| PATCH | `/api/expenses/{id}/cancel` | Employee (own) | Cancel an expense, only while `PENDING` |
| GET | `/api/expenses` | All roles (employee: own) | Search, with filters (below) |
| GET | `/api/expenses/pending` | Manager, Admin | Expenses waiting for review, oldest first |
| PATCH | `/api/expenses/{id}/approve` | Manager, Admin | Approve (never your own expense) |
| PATCH | `/api/expenses/{id}/reject` | Manager, Admin | Reject with `{ "reason": "..." }` (never your own) |
| DELETE | `/api/expenses/{id}` | Admin | Delete an expense for good, in any status → `204` |
| **Reports** | | | |
| GET | `/api/reports/expenses/monthly?year=2026&month=12` | Manager, Admin | Totals for one month |
| POST | `/api/reports/expenses/monthly/generate?year=2026&month=12` | Manager, Admin | Build the monthly report in the background → `202` with a job id |
| GET | `/api/reports/jobs/{jobId}` | Manager, Admin | Check a background report; the result is there once `COMPLETED` |
| GET | `/api/reports/system` | Admin | All-time totals: users by role, expenses by status, top categories |
| **Users (admin)** | | | |
| GET | `/api/admin/users?role=MANAGER` | Admin | List users (the role filter is optional) |
| GET | `/api/admin/users/{id}` | Admin | One user |
| POST | `/api/admin/users` | Admin | Create a user with any role → `201` |
| PATCH | `/api/admin/users/{id}/role` | Admin | Change the role, e.g. `{ "role": "MANAGER" }` |
| PATCH | `/api/admin/users/{id}/status` | Admin | Deactivate `{ "active": false }` or reactivate `{ "active": true }` |
| DELETE | `/api/admin/users/{id}` | Admin | Delete a user with no expenses → `204` |

Status codes not shown are `200 OK`. Passwords are never returned.

**Search filters** for `GET /api/expenses`, all optional:
`status`, `category`, `from` and `to` (dates, e.g. `2026-12-01T00:00:00Z`), `minAmount`, `maxAmount`.

**Pages and sorting** for every list: `?page=0&size=20&sort=amount,desc`.
Pages start at 0, `size` is 20 by default and at most 100.

Example: `GET /api/expenses?status=APPROVED&category=TRAVEL&minAmount=1000&sort=amount,desc`

Common errors: `400` bad input (the response names each wrong field), `401` not logged in,
`403` not allowed, `404` not found, `409` conflict (e.g. email already used, or the expense is no longer `PENDING`).

## Swagger UI

Swagger UI is a web page that lists every endpoint above and lets you try them from the browser.

1. Start the app and open http://localhost:8080/swagger-ui.html
2. Open **Auth → `POST /api/auth/login`**, click **Try it out**, enter a sample account from
   [How to run](#how-to-run), and click **Execute**.
3. Copy the `token` from the response.
4. Click **Authorize** (top right), paste the token without `Bearer `, click **Authorize**, then **Close**.

Every request from the page now sends your token. Endpoints with a lock need it;
`register`, `login` and `refresh` don't. The page itself is open to everyone: it only lists the endpoints.

# 5. Tests, Postman and limitations

## How to run tests

```bash
./mvnw clean verify        # Git Bash
.\mvnw clean verify        # PowerShell
```

This builds the app and runs all 231 tests. It needs neither MongoDB nor `JWT_SECRET`:
the tests replace the database with mocks (stand-ins that return prepared answers).

Run one test class:

```bash
./mvnw test -Dtest=ExpenseServiceTest
```

| Tests | What they check |
|---|---|
| `service/` | The business rules: who may do what, status changes, report totals |
| `controller/` | Each endpoint: status codes, JSON, validation errors, who may call it |
| `security/` | Tokens, URL rules, logged-out tokens |
| `exception/` | Every error turns into the right status and a clear message |
| `repository/`, `util/`, `config/` | The search query, month date ranges, the sample data |

## Postman collection

The `postman/` folder has a ready-made collection: 50 requests, each with a test that checks the status code.

1. In Postman, click **Import** and choose both files in `postman/`.
2. Pick the environment **"Expense Management - local"** (top right).
3. Start the app with the `dev` profile (it adds the sample accounts).
4. Open the collection, click **Run collection**, then **Run**.

| Folder | What it covers |
|---|---|
| Auth | Register, log in (all 3 roles), refresh, log out |
| Employee | Submit, view, edit, cancel, search |
| Manager | Pending list, approve, reject, search with filters |
| Admin | Create, change, deactivate and delete a user; delete an expense |
| Reports | Monthly summary, background report, system report |
| Negative tests | Requests that must fail: `400`, `401`, `403`, `404`, `409` |

The logins save the tokens, so you never copy a token by hand. You can run it again and again.

## Known limitations

- **No teams.** Any manager can review any employee's expense, not just their own team's.
- **One currency.** Amounts have no currency; all are assumed to be the same one.
- **Reports read every expense into memory.** Fine for thousands of expenses; with millions,
  MongoDB should do the counting itself.
- **Background reports are lost on a crash.** A report still waiting or running when the app stops
  stays `PENDING` or `RUNNING`; ask for a new one.
- **Any manager or admin can view any report job** if they know its id.
- **No protection against password guessing.** Many failed logins are not slowed down or blocked.
- **Months are UTC months.** December means 1 December 00:00 UTC up to 1 January 00:00 UTC.
- **Tests use mocks, not a real MongoDB.** The queries were checked by hand against MongoDB, not by automated tests.
- **No "request more information".** The brief's flow diagram shows it, but its statuses and APIs don't;
  a manager rejects with a reason instead.
- **Deleting an expense can't be undone.** There is no recycle bin or history;
  only the app log records which admin deleted which expense.
- **Swagger UI is public.** Anyone can see the list of endpoints (not the data). On a real server you would
  switch it off with `springdoc.api-docs.enabled=false` and `springdoc.swagger-ui.enabled=false`.

# 6. Development notes

## Claude Code session

This project was built with Claude Code, an AI coding assistant that runs in the terminal.

| Item | Value |
|---|---|
| Session ID | `474455a8-dd6c-4fa0-99e2-a3fd0f974835` |
| Resume command | `claude --resume 474455a8-dd6c-4fa0-99e2-a3fd0f974835` |

The resume command works only on the computer where the session was made, because the chat history is saved there.
