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
