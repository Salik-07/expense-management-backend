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
