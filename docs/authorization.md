# How role-based authorization works

- **Authentication** asks "who are you?" It is answered by the login token, see [jwt.md](jwt.md).
- **Authorization** asks "what may you do?" That is this page.

## The three roles

| Role | How you get it | What it may do |
|---|---|---|
| `EMPLOYEE` | Register yourself (always this role) | Submit, edit and cancel your own expenses; see only your own |
| `MANAGER` | An admin creates you or changes your role | See all expenses, approve or reject them, monthly reports |
| `ADMIN` | An admin creates you (the first one comes from the sample data) | Everything a manager can, plus users, deleting expenses and the system report |

The full list of who may call each endpoint is in the [README](../README.md#4-api-endpoint-list).

## Two layers

Every request passes two checks, one after the other:

```text
request ──▶ Layer 1: URL rules ──▶ Layer 2: rules in the service ──▶ done
            "may this role call    "may this user touch this
             this URL at all?"      expense?"
```

Why two? A URL rule only sees the URL and your role. It can't know that expense `6b3014cc...`
belongs to Ali and not to you: that needs the data from the database. So the coarse rules live in
one place, and the data rules live in the service. No controller method checks roles itself.

## Layer 1: URL rules

All in `security/SecurityConfig`, read from top to bottom, and **the first rule that matches wins**:

```java
.requestMatchers(HttpMethod.POST, "/api/expenses").hasRole("EMPLOYEE")
.requestMatchers(HttpMethod.GET, "/api/expenses/pending").hasAnyRole("MANAGER", "ADMIN")
.requestMatchers("/api/reports/system").hasRole("ADMIN")
.requestMatchers("/api/admin/**").hasRole("ADMIN")
.anyRequest().authenticated()     // everything else: any logged-in user
```

| URLs | Who |
|---|---|
| `register`, `login`, `refresh`, the Swagger UI page | Everyone, no token needed |
| Submit, edit, cancel, "my expenses" | Employee |
| Pending list, approve, reject, monthly reports | Manager, Admin |
| System report, `/api/admin/**`, delete an expense | Admin |
| Anything else (e.g. view one expense, search, logout) | Any logged-in user; layer 2 limits what employees see |

`*` in a URL means one part (an id), `**` means everything below it.
`hasRole("ADMIN")` checks that the user has the authority `ROLE_ADMIN`: Spring adds the `ROLE_` part.

## Layer 2: rules in the service

These need the data, so they live in the services, next to the business rules:

| Rule | Where | If broken |
|---|---|---|
| An employee may only view their own expense | `ExpenseService` | `403` |
| Only the employee who submitted an expense may edit or cancel it | `ExpenseService` | `403` |
| Nobody may approve or reject their own expense (e.g. a manager who was promoted from employee) | `ExpenseService` | `403` |
| A search by an employee only returns their own expenses; managers and admins see all | `ExpenseService` | No error: the others are simply left out |
| The last active admin can't be demoted, deactivated or deleted | `UserService` | `409` |

## Where your role comes from

On every request, the app loads you **from the database**, not from the token
(the token's `role` field is only for the client to read). So:

- A role change works at once, even if you are already logged in.
- A deactivated or deleted user is refused on their very next request.

## 401 or 403?

| Status | Meaning | Written by |
|---|---|---|
| `401 Unauthorized` | "We don't know who you are": no token, or an expired, logged-out or invalid one | `security/RestAuthenticationEntryPoint` |
| `403 Forbidden` | "We know who you are, but you may not do this" | `security/RestAccessDeniedHandler` (layer 1) and `GlobalExceptionHandler` (layer 2) |

Both layers send the same `403` message, `"You do not have permission to perform this action"`,
so the caller can't tell which check stopped them.

## How it is tested

- `SecurityConfigTest` and the four controller tests call endpoints with each role and check `401` / `403`.
- `ExpenseServiceTest` and `UserServiceTest` cover the layer-2 rules: not your expense, your own expense, the last admin.
- Before submitting, every endpoint was called with every role and no token, and compared with this table (93 checks, all as expected).
