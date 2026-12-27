# How JWT works in this app

A **JWT** (JSON Web Token) is a signed pass. After you log in, the app gives you one, and you show it
with every request instead of your password.

## The two tokens

| | Access token (the JWT) | Refresh token |
|---|---|---|
| What it is | A signed pass with your user id and email | A long random string, no data inside |
| Sent with | Every request: `Authorization: Bearer <token>` | Only `POST /api/auth/refresh` and `POST /api/auth/logout` |
| Lasts (`dev`) | 1 hour | 7 days |
| Stored by the app | Not stored: the signature proves it's real | Only its SHA-256 hash (a fingerprint), in `refresh_tokens` |

Short access tokens limit the damage if one leaks. The refresh token saves typing your password every hour.

## What's inside an access token

A JWT is three parts joined by dots: `header.payload.signature`.

```text
eyJhbGciOiJIUzI1NiJ9 . eyJqdGkiOiI0ZDIw... . TS5i0CpNkUZ-LSYh...
       header                payload            signature
```

The header and payload are only encoded, not encrypted: anyone can read them (try [jwt.io](https://jwt.io)).
That's why they hold no password or private data. Decoded:

```json
{ "alg": "HS256" }
```

```json
{
  "jti": "4d206b90-31a6-40c8-9745-73fa37de9d15",
  "sub": "ali@example.com",
  "userId": "6b3014caa77ed634fcf1f4e6",
  "role": "EMPLOYEE",
  "iat": 1798313163,
  "exp": 1798316763
}
```

| Field | Meaning |
|---|---|
| `jti` | The token's own random id, so logout can block just this one token |
| `sub` | Who it belongs to (the email) |
| `userId`, `role` | For the client to read. The server never trusts them: it loads the user from the database |
| `iat`, `exp` | Issued at and expires at, in seconds since 1970 (UTC). Here 1 hour apart |

The **signature** is made from the header, the payload and the app's secret key (`JWT_SECRET`).
The algorithm follows the key's length: HS256 (HMAC-SHA256) for the 32-byte key the README makes,
HS384 for 48 bytes, HS512 for 64 bytes.
Change one letter of the payload and the signature no longer matches, so the token is refused.
Only someone with the secret key can make a valid token.

## 1. Login

`POST /api/auth/login` with email and password:

1. Spring Security finds the user, checks the account is active, and compares the password with the stored BCrypt hash.
2. Anything wrong: `401 "Invalid email or password"`, the same message whatever the reason.
3. All good: the app creates an access token and a refresh token and returns both.

## 2. Every request

`JwtAuthenticationFilter` runs before every request and checks the `Authorization: Bearer <token>` header:

| Check | If it fails |
|---|---|
| The signature matches and the token hasn't expired | Not logged in |
| The token's `jti` is not on the logged-out list | Not logged in |
| The user still exists and is active (loaded fresh from the database) | Not logged in |

All checks pass: the request runs as that user, **with the role from the database**.
So a role change or a deactivation works at once, even for someone already logged in.

"Not logged in" means a protected URL answers `401`. No token at all is the same.

## 3. Refresh

`POST /api/auth/refresh` with `{ "refreshToken": "..." }`:

1. The app hashes what you sent and looks it up. Unknown, expired or already used: `401`.
2. It marks the refresh token as used, so **each refresh token works only once** (rotation).
   If an old one comes back, someone may have stolen it: it is refused and a warning is logged.
3. It loads the user fresh. Deleted or deactivated users get `401`.
4. It returns a new access token and a new refresh token, exactly like login.

## 4. Logout

`POST /api/auth/logout`, with the access token in the header and `{ "refreshToken": "..." }` in the body:

1. The access token's `jti` goes on the logged-out list (`revoked_tokens`) until the token would have expired anyway.
   MongoDB deletes the entry by itself after that.
2. The refresh token is marked as used.

Only this login ends. Your other devices keep their own tokens.
When an admin deactivates a user, all of that user's refresh tokens are revoked too.

## Where it lives in the code

| File | Job |
|---|---|
| `security/JwtService` | Creates and checks access tokens |
| `security/JwtAuthenticationFilter` | Checks the token on every request |
| `security/SecurityConfig` | Which URLs are public, which need a login and which role |
| `service/AuthService` | Login, refresh, logout |
| `service/RefreshTokenService` | Creates, uses up and revokes refresh tokens |
| `service/RevokedTokenService` | The logged-out list for access tokens |

All files are under `src/main/java/com/salik/expensemanagement/`.
