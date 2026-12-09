# mono-app

a social microblogging app built with **React** (frontend) and **Spring Boot** (backend).  
users can register, log in, write posts, follow others, and view a personalized feed.

try it here:  
[efeis.github.io/mono-app/](https://efeis.github.io/mono-app/)

the backend runs on Render (free tier, so the first request after a quiet period can take a moment). the frontend runs on GitHub Pages.

---

## features

- **user registration & login** (bcrypt-hashed passwords, session tokens)
- **post creation** — write and share short text posts
- **personalized feed** — see posts from people you follow
- **user profiles** — view and edit your own profile/bio
- **follow/unfollow** other users
- **like/unlike** posts
- **search** for users to follow
- responsive, minimalist design

> all data is stored server-side. the Render demo runs the `demo` profile: an **in-memory H2 database that resets on every deploy** (and every restart). MariaDB is used when you run it with docker compose.  
> the app is intended for demo and portfolio use, so don't expect accounts or posts on the live demo to stick around.

---

## how it works (architecture)

```
github pages (react + vite)  --fetch + bearer token-->  render (spring boot, docker)  -->  h2
local: vite dev server       ----------------------->  docker compose backend      -->  mariadb
```

- **frontend** (`mono-frontend/`):  
  - built with [React](https://react.dev/) + [Vite](https://vitejs.dev/)
  - deployed to GitHub Pages (`/mono-app` subpath) by `.github/workflows/deploy-pages.yml`
  - all backend calls go through `src/api.js`, which adds the session token and sends you back to `/auth` on a 401
  - routes and protected pages via `react-router-dom` (`HashRouter`)
- **backend** (`mono-backend/`):  
  - [Spring Boot](https://spring.io/projects/spring-boot) 3 REST API, Java 21
  - layers: `controllers` → `service` (auth, sessions, follows) → `repository` (spring data jpa) → `model` (jpa entities)
  - tables: `users`, `posts`, `likes`, `follows`, `sessions` (created by hibernate)
  - CORS is configured in one place (`CorsConfig`, from `app.cors.allowed-origins` / `APP_CORS_ALLOWED_ORIGINS`) and allows GitHub Pages by default
- **spring profiles**:

  | profile | database | used by |
  |---|---|---|
  | `demo` | H2 in memory (reset on every deploy and restart) | the backend Docker image by default → Render |
  | default (none) | H2 file at `/data/mono-demo` | running the jar without a profile |
  | `docker` | MariaDB from env vars | `docker compose` |
  | `test` | H2 in memory | the test suite |

---

## authentication

- **passwords** are hashed with **BCrypt** (`spring-security-crypto`, only the crypto module, no spring security filter chain). the hash is never sent back by any endpoint.
- **old accounts** that still have a plain-text password (from before hashing existed) can log in once with that password; it gets re-hashed and saved right away.
- **sessions**: login and register return an opaque random token (32 bytes from `SecureRandom`, base64url). the backend stores only its **sha-256 hash** in the `sessions` table together with the user and an expiry (7 days, `app.session.ttl-hours`). no JWT, nothing to decode on the client.
- the frontend keeps the token in `localStorage` and sends `Authorization: Bearer <token>` with every request.
- every endpoint that **changes data** (create/delete post, like/unlike, follow/unfollow, profile update, logout) needs a valid token. the acting user always comes from the token, never from a `username` param or body field.
  - no / unknown / expired token → **401**
  - valid token, but someone else's post (or another username in the body) → **403**
- **read endpoints** (feed, posts, profiles, search, followers) stay public. if a token is sent, like status is computed for that user and your own profile includes your e-mail; a token that is sent but invalid is still a 401, so the frontend notices an expired session.
- `POST /api/users/logout` deletes the session, so the token stops working immediately (other devices stay logged in).

**limits** (it's a portfolio project, not a bank):
- the token lives in `localStorage`, so an XSS bug could steal it (an httpOnly cookie would be safer but needs CSRF handling).
- no rate limiting or lockout on login, and no password rules.
- login says whether a username exists (`not-found` vs `wrong-password`), and so does `/api/users/exists`.
- no "log out everywhere", no token refresh; a session just ends after 7 days or on logout. expired rows are cleaned up lazily (on lookup and on each new login).
- legacy plain-text passwords stay in the db until that user logs in again.
- profiles (full name and bio) are public to anyone who knows the username; the e-mail is only returned to its owner.
- relies on Render / GitHub Pages for HTTPS.

---

## main components & endpoints

- `/auth`: login/register form
- `/home`: your main feed (posts by you and people you follow)
- `/search`: find users to follow
- `/profile`: your profile page (edit bio, see your posts)
- `/profile/:username`: view other users' profiles

**API** (🔒 = needs `Authorization: Bearer <token>`):  
- `POST /api/users/register` — create account, returns `{result, username, token}` (`result` is `taken` if the name exists, also when two people register it at the same moment)  
- `POST /api/users/login` — authenticate, returns `{result, username, token}`  
- `POST /api/users/logout` 🔒 — end the session  
- `GET /api/posts/feed?username=` — personalized feed  
- `POST /api/posts` 🔒 — create post (`{content}`)  
- `DELETE /api/posts/{id}` 🔒 — delete your own post  
- `POST /api/posts/{id}/like` 🔒 — like/unlike  
- `GET /api/users/profile?username=` — full name and bio; the e-mail only if the token belongs to that user  
- `PUT /api/users/profile` 🔒 — update your profile; the e-mail is trimmed, an empty one means no e-mail, and one that another account already has gives 409 `email-taken`  
- `GET /api/users/search` — search users  
- `POST/DELETE /api/users/follow` 🔒 — follow/unfollow (`{following}`); following a username that doesn't exist gives 404  
- ...and more (see Swagger docs at `/swagger-ui/index.html` on the backend)

---

## controls & UI

- **log in / register:** via `/auth`
- **write a post:** type and submit on `/home`
- **like:** click the heart on a post
- **follow/unfollow:** buttons on user profiles/search results
- **edit profile:** update your bio/email
- **log out:** button on your profile page

---

## running it locally

you need **java 21** and **node 20+** (and docker for the mariadb setup).

### backend with H2 (quickest)

```bash
cd mono-backend
APP_CORS_ALLOWED_ORIGINS=http://localhost:5173 ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo
```

runs on `http://localhost:10000` (or `$PORT`), in-memory db, swagger at `/swagger-ui/index.html`.  
the cors variable is needed because the demo profile only allows github pages by default.

### backend with docker compose + MariaDB

```bash
cp .env.example .env        # then set DB_PASSWORD in .env
docker compose up --build
```

starts MariaDB and the backend with the `docker` profile on `http://localhost:8080`. hibernate creates the tables on first start; data stays in the `db_data` volume (`docker compose down -v` wipes it).

### frontend

```bash
cd mono-frontend
cp .env.example .env        # point VITE_BACKEND_URL at your backend
npm ci
npm run dev                 # http://localhost:5173/mono-app/
```

`.env.production` (committed) holds the Render url used by the GitHub Pages build.

---

## tests

```bash
cd mono-backend
./mvnw test
```

- `ControllerTest` and `AuthIntegrationTest`: MockMvc against the full app with H2 (401/403 rules, bcrypt, legacy password upgrade, logout, feed, likes...)
- `RegisterRaceTest`: the same username reaching the db twice gives `taken`, not a 500
- `FollowServiceTest`, `SessionServiceTest`, `AuthServiceTest`, `BearerAuthTest`: plain unit tests with Mockito, no spring context
- GitHub Actions runs `./mvnw -B test` on every push and pull request (`.github/workflows/backend-tests.yml`)
- coverage report: `mono-backend/target/site/jacoco/index.html` (written by `./mvnw test`)

current coverage (JaCoCo, 79 tests): **89% lines** (334/374), **87% branches** (108/124).

---

## known limitations

- the Render demo uses in-memory H2 (`demo` profile): every deploy (and every restart or free-tier spin-down) starts with an empty database.
- no pagination; the feed shows the latest 20 posts.
- no frontend tests.
- see the auth limits above.

---

## browser support & hosting

- works in all modern browsers (desktop and mobile)
- frontend is pure static files (no server-side rendering)
- backend runs on Render (free tier, so it sleeps when idle), data is lost when the backend is redeployed
- CORS and API URLs configured for GitHub Pages

---

## troubleshooting

- **cannot connect to backend**: try refreshing; backend may be waking up (since i use Render free tier :p)
- **data lost**: the Render backend uses in-memory H2, so every deploy or restart wipes all accounts and posts
- **sent back to the login page**: your session expired or the backend was reset, just log in again
- **UI glitches**: refresh or try a different browser

---

have fun!
