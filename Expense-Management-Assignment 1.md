# Real-Life Spring Boot Assignment

## Expense Management and Approval System

## ~~Business Scenario~~

~~Build a Spring Boot REST API that allows employees to submit expenses and managers to review, approve, or reject them.~~

~~The system should support:~~

- ~~User registration and login~~
- ~~JWT-based authentication~~
- ~~Role-based authorization~~
- ~~Expense submission~~
- ~~Expense approval and rejection~~
- ~~Expense searching and filtering~~
- ~~Monthly expense summaries~~
- ~~Background report generation~~

> ~~**Note:** Spring Security and JWT have not been covered in class. JWT authentication and authorization should be completed as a self-learning component of this assignment.~~

---

## ~~User Roles~~

### ~~Employee~~

~~Employees can:~~

- ~~Register and log in~~
- ~~Create expenses~~
- ~~View their own expenses~~
- ~~View expense details~~
- ~~Update pending expenses~~
- ~~Cancel pending expenses~~

### ~~Manager~~

~~Managers can:~~

- ~~Log in~~
- ~~View expenses submitted by employees~~
- ~~Approve expenses~~
- ~~Reject expenses~~
- ~~View expense summaries~~

### ~~Admin~~

~~Admins can:~~

- ~~Manage users~~
- ~~View all expenses~~
- ~~View system-level reports~~

---

## Suggested Project Structure

```text
controller
service
repository
model
dto
security
exception
config
util
```

Suggested classes:

```text
AuthController
ExpenseController
ReportController
UserService
ExpenseService
ReportService
UserRepository
ExpenseRepository
SecurityConfig
JwtService
JwtAuthenticationFilter
GlobalExceptionHandler
```

---

## ~~1. User Management~~

~~Create a `User` model with the following fields:~~

- ~~`id`~~
- ~~`name`~~
- ~~`email`~~
- ~~`password`~~
- ~~`role`~~
- ~~`createdAt`~~

### ~~User Roles~~

```text
EMPLOYEE
MANAGER
ADMIN
```

### ~~Date and Time Rule~~

~~All date and time fields persisted in MongoDB must use `Instant`.~~

```java
private Instant createdAt;
```

~~Do not use `LocalDate` or `LocalDateTime` for database fields.~~

~~Use UTC-based timestamps, for example:~~

```java
Instant.now()
```

~~Passwords must never be stored as plain text.~~

---

## ~~2. User Registration~~

### ~~Endpoint~~

```text
POST /api/auth/register
```

### ~~Request~~

```json
{
  "name": "Ali Khan",
  "email": "ali@example.com",
  "password": "password123",
  "role": "EMPLOYEE"
}
```

### ~~Requirements~~

- ~~Validate all input fields.~~
- ~~Ensure that the email address is unique.~~
- ~~Encrypt the password before saving it.~~
- ~~Do not return the password in the response.~~
- ~~Assign `createdAt` using `Instant.now()`.~~

### ~~Response~~

```json
{
  "id": "101",
  "name": "Ali Khan",
  "email": "ali@example.com",
  "role": "EMPLOYEE",
  "createdAt": "2026-12-08T10:15:30Z"
}
```

---

## ~~3. User Login and JWT Authentication~~

### ~~Endpoint~~

```text
POST /api/auth/login
```

### ~~Request~~

```json
{
  "email": "ali@example.com",
  "password": "password123"
}
```

### ~~Response~~

```json
{
  "token": "generated-jwt-token",
  "tokenType": "Bearer",
  "expiresIn": 3600
}
```

### ~~JWT Requirements~~

~~Research and implement the following:~~

- ~~JWT token generation~~
- ~~JWT token validation~~
- ~~JWT authentication filter~~
- ~~Password encoding using BCrypt~~
- ~~Stateless session management~~
- ~~Protected endpoints~~
- ~~Role-based authorization~~
- ~~Expiration time for tokens~~

~~Every protected request should include:~~

```http
Authorization: Bearer <jwt-token>
```

---

## ~~4. Expense Management~~

~~Create an `Expense` model with the following fields:~~

- ~~`id`~~
- ~~`title`~~
- ~~`description`~~
- ~~`amount`~~
- ~~`category`~~
- ~~`expenseDate`~~
- ~~`status`~~
- ~~`submittedBy`~~
- ~~`reviewedBy`~~
- ~~`reviewedAt`~~
- ~~`createdAt`~~
- ~~`rejectionReason`~~

### ~~Required Date and Time Types~~

~~All date and time fields in the database model must use `Instant`:~~

```java
private Instant expenseDate;
private Instant createdAt;
private Instant reviewedAt;
```

~~Example:~~

```java
@Document(collection = "expenses")
public class Expense {

    @Id
    private String id;

    private String title;
    private String description;
    private BigDecimal amount;
    private ExpenseCategory category;
    private Instant expenseDate;
    private ExpenseStatus status;
    private String submittedBy;
    private String reviewedBy;
    private Instant reviewedAt;
    private Instant createdAt;
    private String rejectionReason;
}
```

~~Use `BigDecimal` for monetary values instead of `double`.~~

### ~~Expense Categories~~

```text
TRAVEL
FOOD
ACCOMMODATION
OFFICE_SUPPLIES
TRAINING
OTHER
```

### ~~Expense Statuses~~

```text
PENDING
APPROVED
REJECTED
CANCELLED
```

---

## ~~5. Create an Expense~~

### ~~Endpoint~~

```text
POST /api/expenses
```

~~Only authenticated employees can create expenses.~~

### ~~Request~~

```json
{
  "title": "Client Meeting Travel",
  "description": "Taxi fare for client meeting",
  "amount": 2500.00,
  "category": "TRAVEL",
  "expenseDate": "2026-12-08T09:30:00Z"
}
```

~~The expense should automatically contain:~~

- ~~The logged-in employee~~
- ~~`PENDING` status~~
- ~~`createdAt` using `Instant.now()`~~

---

## ~~6. Required Expense APIs~~

### ~~Get My Expenses~~

```text
GET /api/expenses/my
```

~~Return expenses created by the currently logged-in employee.~~

### ~~Get Expense by ID~~

```text
GET /api/expenses/{id}
```

~~Rules:~~

- ~~Employees can view their own expenses.~~
- ~~Managers and admins can view expenses according to their permissions.~~
- ~~Return `404 NOT FOUND` if the expense does not exist.~~

### ~~Update a Pending Expense~~

```text
PUT /api/expenses/{id}
```

~~Only the employee who created the expense can update it.~~

~~An expense can be updated only when its status is `PENDING`.~~

~~Approved, rejected, or cancelled expenses must not be updated.~~

### ~~Cancel an Expense~~

```text
PATCH /api/expenses/{id}/cancel
```

~~Only the employee who created the expense can cancel it.~~

~~Only pending expenses can be cancelled.~~

### ~~Get Pending Expenses~~

```text
GET /api/expenses/pending
```

~~Only managers and admins can access this endpoint.~~

### ~~Approve an Expense~~

```text
PATCH /api/expenses/{id}/approve
```

~~Only managers and admins can approve expenses.~~

~~The system should update:~~

- ~~Status to `APPROVED`~~
- ~~`reviewedBy`~~
- ~~`reviewedAt` using `Instant.now()`~~

### ~~Reject an Expense~~

```text
PATCH /api/expenses/{id}/reject
```

~~Only managers and admins can reject expenses.~~

~~Request body:~~

```json
{
  "reason": "Receipt is missing"
}
```

~~The rejection reason must be stored in the expense record.~~

---

## ~~7. MongoDB and Repository Requirements~~

~~Create repositories using `MongoRepository`:~~

```java
public interface UserRepository extends MongoRepository<User, String> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);
}
```

```java
public interface ExpenseRepository extends MongoRepository<Expense, String> {

    List<Expense> findBySubmittedBy(String submittedBy);

    List<Expense> findByStatus(ExpenseStatus status);

    List<Expense> findByCategory(ExpenseCategory category);
}
```

~~Use the repository only from the service layer. Controllers must not directly access repositories.~~

---

## ~~8. Query Parameters and Filtering~~

~~Implement filtering using query parameters.~~

### ~~Filter by Status~~

```text
GET /api/expenses?status=PENDING
```

### ~~Filter by Category~~

```text
GET /api/expenses?category=TRAVEL
```

### ~~Filter by Instant Range~~

```text
GET /api/expenses?from=2026-12-01T00:00:00Z&to=2026-12-31T23:59:59Z
```

~~Both query parameters must be parsed as `Instant`.~~

### ~~Filter by Amount~~

```text
GET /api/expenses?minAmount=1000&maxAmount=10000
```

### ~~Combined Filters~~

```text
GET /api/expenses?status=APPROVED&category=TRAVEL
```

~~The API should return only expenses matching all supplied filters.~~

---

## ~~9. Monthly Expense Summary~~

### ~~Endpoint~~

```text
GET /api/reports/expenses/monthly?year=2026&month=12
```

~~The database fields must remain `Instant`. Convert the requested year and month to an UTC `Instant` range when querying MongoDB.~~

~~Return a summary such as:~~

```json
{
  "year": 2026,
  "month": 12,
  "totalExpenses": 25,
  "totalAmount": 150000.00,
  "approvedAmount": 100000.00,
  "rejectedAmount": 20000.00,
  "pendingAmount": 30000.00,
  "categorySummary": {
    "TRAVEL": 50000.00,
    "FOOD": 25000.00,
    "TRAINING": 30000.00
  }
}
```

~~Use Java Streams to:~~

- ~~Group expenses by category~~
- ~~Calculate totals~~
- ~~Filter by status~~
- ~~Count expenses~~
- ~~Calculate total amounts~~

---

## ~~10. Technical Requirements~~

### ~~Spring Boot~~

~~Use Spring Boot to build the application.~~

### ~~Dependency Injection~~

~~Use constructor-based dependency injection in:~~

- ~~Controllers~~
- ~~Services~~
- ~~Repositories and other Spring components where applicable~~

~~Do not use field injection.~~

### ~~Validation~~

~~Apply validation such as:~~

```java
@NotBlank
@Email
@NotNull
@Positive
@Size
```

~~Return meaningful validation errors.~~

~~Example:~~

```json
{
  "amount": "Amount must be greater than zero",
  "category": "Category is required"
}
```

### ~~Global Exception Handling~~

~~Create a global exception handler using:~~

```java
@RestControllerAdvice
```

~~Handle:~~

- ~~Validation exceptions~~
- ~~Invalid credentials~~
- ~~Resource not found~~
- ~~Unauthorized access~~
- ~~Forbidden access~~
- ~~Invalid expense status changes~~
- ~~Duplicate email~~
- ~~Unexpected exceptions~~

### ~~Jackson~~

~~Use Jackson for:~~

- ~~Request JSON deserialization~~
- ~~Response JSON serialization~~
- ~~Serializing and deserializing `Instant`~~
- ~~Formatting date/time values as ISO-8601 strings~~
- ~~Preventing sensitive fields such as passwords from appearing in responses~~

~~The password must never appear in an API response.~~

### ~~Logging~~

~~Add logging for:~~

- ~~User registration~~
- ~~Login attempts~~
- ~~Expense creation~~
- ~~Expense approval and rejection~~
- ~~Validation failures~~
- ~~Unexpected exceptions~~

~~Do not log:~~

- ~~Passwords~~
- ~~JWT tokens~~
- ~~Sensitive user information~~

~~Example:~~

```java
log.info("Expense created successfully. expenseId={}", expenseId);
```

### ~~Application Profiles~~

~~Create at least two profiles:~~

```text
application-dev.properties
application-test.properties
```

~~Configure separately:~~

- ~~MongoDB database names~~
- ~~Logging levels~~
- ~~JWT expiration time~~
- ~~Application port~~

~~Example:~~

```properties
spring.profiles.active=dev
```

---

## ~~11. Multithreading Requirement~~

~~Create a background task that generates an expense report asynchronously.~~

~~For example:~~

- ~~Generate a monthly report in the background.~~
- ~~Log when report generation starts and completes.~~
- ~~Prevent the API request from blocking while the report is generated.~~

~~The team may use:~~

- ~~`ExecutorService`~~
- ~~`CompletableFuture`~~
- ~~Spring `@Async`~~

~~This part should be implemented after completing the basic API.~~

---

## ~~12. Unit Testing Requirements~~

~~Write unit tests using JUnit and Mockito for:~~

- ~~Successful user registration~~
- ~~Duplicate email registration~~
- ~~Successful login~~
- ~~Invalid login~~
- ~~Expense creation~~
- ~~Expense not found~~
- ~~Expense approval~~
- ~~Expense rejection~~
- ~~Invalid status transition~~
- ~~Unauthorized access~~
- ~~Monthly expense calculation~~

~~Test at least:~~

- ~~Service layer~~
- ~~Controller layer~~
- ~~Exception handling~~

~~Use Mockito stubbing for repository and service dependencies.~~

---

## ~~Expected HTTP Status Codes~~

| ~~Scenario~~ | ~~Status~~ |
|---|---|
| ~~User registered~~ | ~~`201 CREATED`~~ |
| ~~Login successful~~ | ~~`200 OK`~~ |
| ~~Expense created~~ | ~~`201 CREATED`~~ |
| ~~Data retrieved successfully~~ | ~~`200 OK`~~ |
| ~~Expense cancelled~~ | ~~`200 OK`~~ |
| ~~Expense deleted successfully~~ | ~~`204 NO CONTENT`~~ |
| ~~Invalid request~~ | ~~`400 BAD REQUEST`~~ |
| ~~Missing or invalid token~~ | ~~`401 UNAUTHORIZED`~~ |
| ~~Insufficient role permissions~~ | ~~`403 FORBIDDEN`~~ |
| ~~Resource not found~~ | ~~`404 NOT FOUND`~~ |
| ~~Duplicate email~~ | ~~`409 CONFLICT`~~ |
| ~~Unexpected error~~ | ~~`500 INTERNAL SERVER ERROR`~~ |

---

## ~~Restrictions~~

- ~~Use MongoDB for data storage.~~
- ~~Use `MongoRepository`.~~
- ~~Use constructor-based dependency injection.~~
- ~~Do not use field injection.~~
- ~~Do not store passwords as plain text.~~
- ~~Do not return passwords in API responses.~~
- ~~Do not log passwords or JWT tokens.~~
- ~~Do not hardcode authorization decisions inside every controller method.~~
- ~~Use Spring Security configuration for endpoint protection.~~
- ~~Use `@RestControllerAdvice` for global exception handling.~~
- ~~Use Java Streams where collection processing is required.~~
- ~~Use `Instant` for all date/time fields persisted in MongoDB.~~
- ~~Use `BigDecimal` for monetary values.~~

---

## Suggested API Flow

```text
Register User
     |
     v
Login
     |
     v
Receive JWT Token
     |
     v
Send Token with Protected Requests
     |
     v
Create Expense
     |
     v
Manager Reviews Expense
     |
     +--> Approve
     |
     +--> Reject
     |
     +--> Request More Information
```

---

## ~~Deliverables~~

~~Each team member or group must submit:~~

- ~~Complete Spring Boot source code~~
- ~~MongoDB setup instructions~~
- ~~`README.md`~~
- ~~API endpoint documentation~~
- ~~Postman collection~~
- ~~Unit tests~~
- ~~Sample configuration files~~
- ~~Database sample data~~
- ~~Explanation of JWT implementation~~
- ~~Explanation of role-based authorization~~

---

## ~~README Requirements~~

~~The `README.md` must include:~~

- ~~Project description~~
- ~~Technologies used~~
- ~~How to run the application~~
- ~~MongoDB configuration~~
- ~~Available profiles~~
- ~~API endpoint list~~
- ~~Authentication instructions~~
- ~~Sample login request~~
- ~~Sample protected request~~
- ~~How to run tests~~
- ~~Known limitations~~

---

## Expected Learning Outcomes

After completing this assignment, the team should be able to:

- Design a real-world Spring Boot application.
- Build REST APIs using Spring Boot.
- Use MongoDB and `MongoRepository`.
- Apply constructor-based dependency injection.
- Validate incoming requests.
- Handle exceptions globally.
- Implement authentication using JWT.
- Implement role-based authorization.
- Serialize and deserialize JSON using Jackson.
- Handle MongoDB date/time fields using `Instant`.
- Use Java Streams for reporting.
- Use application profiles.
- Write unit tests using JUnit and Mockito.
- Use multithreading for background processing.
- Add useful and secure application logging.
- Organize code using a maintainable layered architecture.
