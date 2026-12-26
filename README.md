# Expense Management & Approval System

A REST API where employees submit their expenses, and managers approve or reject them.

## Project description

| Who | What they can do |
|---|---|
| **Employee** | Register, log in, submit an expense, edit or cancel it while it is still pending, see their own expenses |
| **Manager** | See the pending expenses, approve or reject them (never their own), search all expenses, see monthly summaries |
| **Admin** | Everything a manager can do, plus manage users and see a system-wide report |

How an expense moves:

```text
PENDING ──approve──▶ APPROVED
   │ ├────reject───▶ REJECTED   (a reason is required)
   └─────cancel────▶ CANCELLED  (by the employee who submitted it)
```

Once an expense is approved, rejected or cancelled, it can't change again.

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
| Postman | A ready-made collection for trying every endpoint |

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
