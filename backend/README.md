# Library Management System - Backend

Spring Boot + MySQL backend for a library management system.

**Status: Phase 3 complete** - search, filtering, pagination, a content-based
TF-IDF recommendation engine and library analytics, on the Phase 1 + 2
foundation. The React client follows in Phase 4.

---

## Tech stack

| Layer | Choice |
|---|---|
| Language | Java 21 (LTS) |
| Framework | Spring Boot 3.5.16 |
| Persistence | Spring Data JPA / Hibernate 6.6 |
| Database | MySQL 8 (H2 for the `dev` profile and tests) |
| Validation | Jakarta Bean Validation |
| Build | Maven |

---

## Running it

### Option A - no MySQL needed (`dev` profile)

Runs against an in-memory H2 database with seed data. Good for a first look.

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

App: `http://localhost:8080` — H2 console: `http://localhost:8080/h2-console`
(JDBC URL `jdbc:h2:mem:library_db`, user `sa`, blank password).

Data is in memory and is lost on shutdown.

### Option B - MySQL (the real target)

1. Install MySQL 8 and make sure the service is running.
2. Set the password in your environment. The application defines no default,
   so that no credential is ever committed to Git.

   > **If `DB_PASSWORD` is unset you get `Access denied for user 'root'@'localhost'
   > (using password: YES)`.** That message is misleading: Spring passes the
   > unresolved literal `${DB_PASSWORD}` as the password, so it looks like a wrong
   > password rather than a missing variable. Check the variable before you go
   > hunting for a credential problem.

   PowerShell (current session):
   ```powershell
   $env:DB_PASSWORD = "your_mysql_password"
   ```
   PowerShell (persistent):
   ```powershell
   [Environment]::SetEnvironmentVariable("DB_PASSWORD", "your_mysql_password", "User")
   ```
   Git Bash:
   ```bash
   export DB_PASSWORD="your_mysql_password"
   ```

3. Run:
   ```bash
   mvn spring-boot:run
   ```

The schema is created automatically (`createDatabaseIfNotExist=true` plus
Hibernate `ddl-auto=update`).

**Seed reference data** once, so books have an author and category to point at:

```sql
USE library_db;

INSERT INTO roles (name) VALUES ('ADMIN'), ('LIBRARIAN'), ('MEMBER');

INSERT INTO authors (first_name, last_name, biography) VALUES
  ('Robert C.', 'Martin', 'Author of Clean Code.'),
  ('Joshua', 'Bloch', 'Author of Effective Java.');

INSERT INTO categories (name, description) VALUES
  ('Software Engineering', 'Craft and design of software.'),
  ('Programming Languages', 'Language-specific references.');
```

### Overridable environment variables

| Variable | Default | Notes |
|---|---|---|
| `DB_HOST` | `localhost` | |
| `DB_PORT` | `3306` | |
| `DB_NAME` | `library_db` | |
| `DB_USERNAME` | `root` | |
| `DB_PASSWORD` | *(none)* | **Required.** No default by design. |
| `BOOTSTRAP_ADMIN_EMAIL` | *(none)* | First-run only. See "First run on an empty database". |
| `BOOTSTRAP_ADMIN_PASSWORD` | *(none)* | First-run only. Clear it once the account exists. |
| `SWAGGER_ENABLED` | `true` | `false` switches off the docs **and** the filter-chain rules that permit them. |
| `RESERVATION_EXPIRY_CRON` | `0 15 0 * * *` | Expiry sweep schedule. `-` disables it; the API stays correct either way. |


### Verified working setup

Confirmed end to end against **MySQL 8.0.46** on Windows:

```powershell
# one-time: persist the password at User scope
[Environment]::SetEnvironmentVariable("DB_PASSWORD", "<your password>", "User")
```

```sql
-- optional; the JDBC URL would auto-create it, but this controls the charset
CREATE DATABASE IF NOT EXISTS library_db
  CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

```bash
mvn spring-boot:run
```

Hibernate then creates all 10 tables, 10 foreign keys and 6 unique constraints
on first start. `utf8mb4` is verified: a title containing an emoji stores as the
4-byte sequence `F09F939A`, which MySQL's legacy 3-byte `utf8` cannot hold.

### Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| `Access denied ... (using password: YES)` | `DB_PASSWORD` unset, so the literal placeholder was sent | Set the variable; use `"User"` scope, not `"Process"` |
| `Unknown database 'library_db'` | Auto-create blocked by privileges | Run the `CREATE DATABASE` above as a privileged user |
| `Communications link failure` | MySQL not running | `Get-Service MySQL80` |
| Password containing `$` not accepted | PowerShell expanded it as a variable | Use single quotes when setting it |


---

## API

| Method | Endpoint | Success | Errors |
|---|---|---|---|
| GET | `/api/books` | 200 | - |
| GET | `/api/books/{id}` | 200 | 404 |
| POST | `/api/books` | 201 + `Location` | 400, 404, 409 |
| PUT | `/api/books/{id}` | 200 | 400, 404, 409 |
| DELETE | `/api/books/{id}` | 204 | 404, **409 if the title has loan history** |

### Create a book

```bash
curl -X POST http://localhost:8080/api/books \
  -H "Content-Type: application/json" \
  -d '{
        "title": "Clean Code",
        "isbn": "9780132350884",
        "description": "A Handbook of Agile Software Craftsmanship.",
        "publicationYear": 2008,
        "authorId": 1,
        "categoryId": 1
      }'
```

```json
{
  "id": 1,
  "title": "Clean Code",
  "isbn": "9780132350884",
  "description": "A Handbook of Agile Software Craftsmanship.",
  "publicationYear": 2008,
  "author":   { "id": 1, "fullName": "Robert C. Martin" },
  "category": { "id": 1, "name": "Software Engineering" },
  "totalCopies": 4,
  "availableCopies": 2
}
```

### Error format

Every failure returns the same shape:

```json
{
  "timestamp": "2026-09-12T17:23:20.505",
  "status": 404,
  "error": "BOOK_NOT_FOUND",
  "message": "Book with ID 999 was not found",
  "path": "/api/books/999"
}
```

Validation failures add a `fieldErrors` array listing every rejected field at once.

---

## Design notes

### Book vs. BookCopy

`Book` is the bibliographic record - the *title*. `BookCopy` is one physical
object on a shelf. "Clean Code" is one `Book` row and four `BookCopy` rows.

This split is what makes the rest of the system possible:

- A loan references a **copy**, so the library knows which object a member holds
  and who is responsible for damaging it.
- Copy #2 lost and copy #4 damaged are expressible; a single `quantity` column
  cannot represent that.
- Availability is **counted** from copy statuses, never stored. A stored counter
  must be updated on every loan and return and drifts from reality the first time
  an update is missed.

A `Reservation`, by contrast, points at a **`Book`** - a member reserves the
title, not a specific object, so any returned copy can satisfy the hold.

### Cascade policy

`CascadeType.ALL` + `orphanRemoval` appears in exactly one place:
`Book -> BookCopy`, because a copy is meaningless without its book. Everywhere
else there is no cascade - deleting a user must never silently delete their
borrowing history or unpaid fines.

### Enum storage: VARCHAR, not native MySQL ENUM

Enum fields carry `@JdbcTypeCode(SqlTypes.VARCHAR)` alongside
`@Enumerated(EnumType.STRING)`.

Without it, Hibernate maps them to MySQL's native `ENUM` type, then fails to
match that type against its own expected metadata - so with `ddl-auto=update` it
re-issued `ALTER TABLE ... MODIFY COLUMN` for all 7 enum columns on **every**
startup. In MySQL that rebuilds the entire table, and it would defeat the
`ddl-auto=validate` + Flyway setup planned for Phase 5.

With VARCHAR, startup is idempotent (verified: 0 DDL statements against an
existing schema) and adding a new constant in Phase 2 requires no DDL at all.

The cost is that the database no longer rejects an invalid status string on its
own. `@Enumerated(EnumType.STRING)` still guarantees the application can only
write real constants, and an unrecognised value fails loudly on read.

Note: the `hibernate.type.preferred_enum_jdbc_type=VARCHAR` property does **not**
work for this - an explicit `@Enumerated` takes precedence over it.

### Known trade-off

`Book -> Author` is Many-to-One, so a book has exactly one author. Real
catalogues use Many-to-Many for co-authored works. Converting later means adding
a join table and changing the mapping; no data is lost.

---

## Project layout

```
src/main/java/com/library/
├── controller/   HTTP endpoints - thin, no business logic
├── service/      business rules and transaction boundaries
├── repository/   Spring Data JPA interfaces
├── entity/       JPA entities (+ enums/ for fixed states)
├── dto/          request/response records - entities never cross HTTP
└── exception/    custom exceptions + @RestControllerAdvice handler
```

There is no `config/` package yet: Phase 1 needs no programmatic configuration.
It arrives in Phase 2 with `SecurityConfig`.

---

## Tests

```bash
mvn test
```

Tests always run against H2, never a real MySQL database.

---

## Phase 2: authentication and library operations

### Extra environment variable

| Variable | Default | Notes |
|---|---|---|
| `JWT_SECRET` | *(none)* | **Required.** 32+ chars; validated at startup. |
| `JWT_EXPIRATION_MS` | `3600000` | Token lifetime (1 hour). |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://localhost:3000` | Explicit list, never `*`. |

```powershell
[Environment]::SetEnvironmentVariable("JWT_SECRET", "<48+ random chars>", "User")
```

### Business rules (all configurable)

```properties
library.loan.period-days=14
library.loan.max-active-per-member=5
library.renewal.max-count=2
library.reservation.expiry-days=7
library.fine.per-day=5.00
```

### Endpoints

| Method | Endpoint | Access |
|---|---|---|
| POST | `/api/auth/register` | public (always creates a MEMBER) |
| POST | `/api/auth/login` | public |
| POST | `/api/auth/logout` | authenticated |
| GET/PUT | `/api/users/me` | authenticated |
| POST | `/api/borrowings` | member (self) / staff (any member) |
| GET | `/api/borrowings/my` | authenticated |
| GET | `/api/borrowings/all`, `/overdue` | LIBRARIAN, ADMIN |
| POST | `/api/borrowings/{id}/return`, `/renew` | owner or staff |
| POST | `/api/reservations` | authenticated |
| GET | `/api/reservations/my` | authenticated |
| DELETE | `/api/reservations/{id}` | owner or staff |
| GET | `/api/fines/my`, `/my/outstanding` | authenticated |
| POST | `/api/fines/{id}/pay`, `/waive` | LIBRARIAN, ADMIN |
| GET | `/api/copies`, `/api/copies?bookId={id}` | LIBRARIAN, ADMIN |
| GET | `/api/copies/{id}` | LIBRARIAN, ADMIN |
| POST | `/api/copies` | LIBRARIAN, ADMIN |
| PATCH | `/api/copies/{id}/status` | LIBRARIAN, ADMIN |
| DELETE | `/api/copies/{id}` | LIBRARIAN, ADMIN |
| GET/POST | `/api/admin/users` | ADMIN |
| PUT | `/api/admin/users/{id}/status`, `/roles/{role}` | ADMIN |

`GET /api/books` now requires a token; write operations require LIBRARIAN or ADMIN.

### Bootstrapping the first admin

Registration always yields a MEMBER, and only an ADMIN can create staff - so the
first admin is promoted once, by hand:

```sql
INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u, roles r
WHERE u.email = 'you@example.com' AND r.name = 'ADMIN';
```

Log in again afterwards: roles are carried in the token, so an existing one still
says MEMBER until it is reissued. Every later staff account goes through
`POST /api/admin/users`.

### Notes on the security design

**Logout does not revoke.** A signed JWT stays valid until it expires; the server
stores no token, which is what makes it stateless. `POST /api/auth/logout` clears
the context and tells the client to discard the token, and says so in its own
response body. Real revocation needs a denylist store, deliberately out of scope.
The mitigation is the short `app.jwt.expiration-ms`.

**Role changes are not immediate** for the same reason - roles live in the token,
so a change takes effect on next login.

**CSRF is disabled**, which is correct for a stateless bearer-token API: the
attack relies on browsers attaching cookies automatically, and nothing here
authenticates by cookie.

**Concurrency.** Borrowing selects a copy with `SELECT ... FOR UPDATE`
(`@Lock(PESSIMISTIC_WRITE)`), ordered by id and with a 5s lock timeout. Verified:
two simultaneous requests for the last copy produce exactly one 201 and one 409.


**Inventory rules.** Copy management is staff-only and deliberately NOT nested
under `/api/books/{id}/copies`: `GET /api/books/**` is open to any authenticated
user, so nesting would expose accession numbers and damaged/lost objects to every
member. Members get what they need from the availability counts on the book.

Two invariants are enforced, both protecting the rule that a copy's status must
never contradict whether a loan holds it:

- `BORROWED` cannot be set by hand - it belongs to the borrowing transaction.
  Setting it manually would create a copy marked borrowed with nothing recording
  who has it: unreturnable, and permanently missing from availability counts.
- A copy with an open loan cannot change status at all. `AVAILABLE` would allow
  double-lending; `DAMAGED`/`LOST` would leave a closed-looking copy attached to
  a live borrowing. Process the return first.

Deletion is narrow by design: only a copy that has NEVER been lent can be
removed, for a mistyped accession number. Once a copy has loan history the
borrowings referencing it are the audit trail, so withdrawing it is a status
change to `MAINTENANCE`, `DAMAGED` or `LOST`.

### Tests

```bash
mvn test    # 267 tests, H2 only, never touches MySQL
```

- `BorrowingServiceTest` - 16 Mockito tests over the lending rules
- `ReservationServiceTest` - 7 Mockito tests over the hold rules
- `BookCopyServiceTest` - 15 Mockito tests over the inventory rules
- `AuthFlowIntegrationTest` - 18 MockMvc tests through the real filter chain
- `LibraryManagementApplicationTests` - context smoke test

---

## Phase 3: search, recommendations and analytics

### Search, filtering, pagination, sorting

One endpoint serves every combination of filters. Each parameter is optional, and
an absent one is simply not applied - so this is both a text search and a
filtered browse.

```
GET /api/books/search
      ?q=            text across title, description, author, category, ISBN
      &category=     category name (partial, case-insensitive)
      &categoryId=   exact category id
      &authorName=   matches given OR family name
      &authorId=     exact author id
      &available=    true = at least one copy on the shelf
      &yearFrom= &yearTo=
      &page=0 &size=20          size capped at 100
      &sort=title|year|id[,asc|desc] | newest | oldest
```

Examples:

```bash
curl -H "Authorization: Bearer $TOKEN" \
  "localhost:8080/api/books/search?q=algorithms"

curl -H "Authorization: Bearer $TOKEN" \
  "localhost:8080/api/books/search?category=Fantasy&available=true&sort=newest"

curl -H "Authorization: Bearer $TOKEN" \
  "localhost:8080/api/books/search?yearFrom=1900&yearTo=1970&page=1&size=5"
```

The response carries the content plus `page`, `size`, `totalElements`,
`totalPages`, `first`, `last`.

**Sorting is whitelisted, and that is a security boundary rather than a
convenience.** Spring Data will bind any property path a client sends, so an
unchecked `sort` lets a caller order by fields the API never exposes
(`author.biography`) and probe the schema by observing which names error. Unknown
fields return 400.

**Two queries per request, regardless of catalogue size.** Fetching the `copies`
collection together with a `Pageable` makes Hibernate warn `HHH90003004` and
paginate *in memory* - it loads every matching row into the JVM and slices the
list in Java. So search joins only `author` and `category` (to-one, which cannot
multiply rows) and gets copy counts from one `GROUP BY` aggregate over just that
page of ids. Verified: a page-2 request issues count + page (`LIMIT`) + one
grouped count, and zero in-memory pagination warnings.

Availability is a correlated subquery, never a join on `copies` - a join would
duplicate a book row per copy and break both `COUNT` and the page contents.

### Recommendation engine

**This is a CONTENT-BASED recommender.** A book is recommended because its *text*
resembles the text of books the member has read. It never looks at what other
members borrowed, so this is not collaborative filtering. The practical
consequence: it works for a brand-new title with no borrowing history at all, but
it can only recommend more of what someone already reads.

```
member id (from the JWT, never a parameter)
   -> distinct book ids ever borrowed            [history]
   -> centroid of their TF-IDF vectors           [preference profile]
   -> cosine similarity vs every other book      [scoring]
   -> rank, exclude, limit                       [recommendations]
```

#### The document

Each book becomes one text document from four fields:

```
title + description + author full name + category name
```

ID, ISBN and publication year are excluded: an ISBN is a random number and "2018"
is not a topic. They stay fully searchable and filterable, just not
comparable-by-similarity. Category names are included, which is what makes the
engine work across a general catalogue where some descriptions are thin.

#### Preprocessing

Five deterministic steps: lowercase, strip punctuation to separators, split on
whitespace, drop stop words, drop single-character tokens. No stemming, so
"algorithm" and "algorithms" stay distinct - an accepted trade-off in favour of an
inspectable pipeline with no extra dependency.

Stop-word removal is load-bearing: "the" and "of" appear in nearly every
description, so without it two unrelated books would share many terms and the
similarity would measure grammar rather than subject matter.

#### TF-IDF

```
tf(t,d)  = count(t,d) / |d|                       length-normalised
idf(t)   = ln( (1 + N) / (1 + df(t)) ) + 1        smoothed
weight   = tf x idf, then L2-normalised per document
```

`tf` is divided by document length so a 400-word description does not outrank a
60-word one merely for being longer.

The `+1` terms in `idf` matter. Textbook `ln(N/df)` returns **exactly 0** for a
term present in every document, deleting it from every vector - and in a small
catalogue that silently erases useful vocabulary. Smoothing keeps every weight
strictly positive while preserving the rare-over-common ranking. This is the same
formulation as scikit-learn's `TfidfVectorizer(smooth_idf=True)`, reimplemented
in plain Java with **no ML dependency**.

L2 normalisation makes every book a unit vector, so cosine depends only on the
mix of topics, never on how much text a book happens to have.

#### Cosine similarity

```
cos(A,B) = (A . B) / (||A|| x ||B||)
```

Cosine rather than Euclidean distance because it measures the *angle* and ignores
magnitude - a long and a short description on the same subject should score as
similar. Vectors are sparse maps, and the implementation iterates the smaller one,
since only shared terms contribute to the dot product.

**Zero vectors return exactly 0.0, never NaN.** A book whose text is entirely stop
words produces an empty vector; dividing by its zero norm would give NaN, and one
NaN poisons a whole ranking because every comparison against it is false. The
result is also clamped to [0,1] against floating-point drift.

#### User preference profile

The **centroid** (arithmetic mean) of the L2-normalised vectors of every book the
member has borrowed:

```
profile[t] = (1/|H|) x SUM over b in H of vec_b[t]
```

Averaging is why the engine cannot simply echo the most recent borrow: terms
*shared* across several borrowed books survive averaging at full weight, while
terms unique to one book are divided down. No recency weighting, which keeps the
result explainable.

#### Candidate filtering

Every book the member has **ever** borrowed is excluded, returned ones included.
Without that they would score highest - the profile is built from them - and fill
every slot with books already read.

Books with zero available copies are **kept**, and carry `availableCopies` and
`available` separately. A book can be highly relevant while entirely on loan;
relevance and borrowability are different questions, and the client decides how to
present them.

Scores at or below 0.01 are dropped, so the tail of a list is never padded with
near-zero noise dressed up as a recommendation.

#### New-member fallback

No history means no profile. Rather than fake one, the response says so:

| `strategy` | meaning |
|---|---|
| `PERSONALIZED_TFIDF` | real cosine scores against a real profile |
| `FALLBACK_POPULAR` | ranked by library-wide borrow count; `similarityScore` is **absent from the JSON**, not 0 |

#### Explanations are truthful

Cosine similarity is a sum of per-term products, so the largest
`profile[t] x book[t]` products *are* the reason for a match. `matchedTerms` is
taken straight from that arithmetic. The engine never claims "you like this
author" or "readers like you enjoyed this" - it measured neither.

#### Performance

An immutable in-memory `TfIdfModel` snapshot, built lazily and cached, then
invalidated by a Spring `ApplicationEvent` that `BookService` publishes on
create, update and delete. An event rather than a direct call, because
`RecommendationService` already depends on `BookRepository` and a direct
dependency would be circular. Invalidate-and-rebuild-lazily, not rebuild-now:
adding ten books fires ten events but builds one model.

No Redis, no Elasticsearch, no vector database, no Python service.

#### Endpoints

| Method | Endpoint | Access |
|---|---|---|
| GET | `/api/recommendations?limit=` | authenticated (own history only) |
| GET | `/api/recommendations/similar/{bookId}?limit=` | authenticated |
| GET | `/api/recommendations/model` | LIBRARIAN, ADMIN |

**There is no `userId` parameter, by design.** The member comes from the
authenticated principal, so `?userId=5` is ignored rather than honoured - a
reading history is private, and not even an admin can pull one member's
personalised list through this API.

Example flow, for a member whose history is Dune, Mistborn and Foundation:

```bash
curl -H "Authorization: Bearer $TOKEN" "localhost:8080/api/recommendations?limit=3"
```

```json
{
  "strategy": "PERSONALIZED_TFIDF",
  "basis": "Ranked by cosine similarity between the TF-IDF profile of the 4 title(s) you have borrowed and every other book in the catalogue.",
  "historySize": 4,
  "catalogueSize": 29,
  "recommendations": [
    {
      "bookId": 13,
      "title": "The Left Hand of Darkness",
      "authorName": "Ursula K. Le Guin",
      "categoryName": "Science Fiction",
      "similarityScore": 0.1777,
      "matchedTerms": ["fiction", "science", "world", "galactic"],
      "explanation": "Similar to books you have borrowed; shared topics include fiction, science, world, galactic.",
      "totalCopies": 1,
      "availableCopies": 1,
      "available": true
    }
  ]
}
```

### Analytics

All aggregation happens in MySQL - `COUNT`, `SUM`, `GROUP BY` - and only aggregate
rows cross into Java.

| Method | Endpoint | Access |
|---|---|---|
| GET | `/api/analytics/overview` | LIBRARIAN, ADMIN |
| GET | `/api/analytics/catalog` | LIBRARIAN, ADMIN |
| GET | `/api/analytics/users` | LIBRARIAN, ADMIN |
| GET | `/api/analytics/borrowing` | LIBRARIAN, ADMIN |
| GET | `/api/analytics/fines` | LIBRARIAN, ADMIN |
| GET | `/api/analytics/reservations` | LIBRARIAN, ADMIN |
| GET | `/api/analytics/popular-books?limit=` | LIBRARIAN, ADMIN |
| GET | `/api/analytics/popular-categories?limit=` | LIBRARIAN, ADMIN |
| GET | `/api/analytics/borrowing-trend?months=` | LIBRARIAN, ADMIN |

Three deliberate details:

- **Overdue counts come from a date comparison**, not `status = OVERDUE`. Nothing
  runs at midnight to rewrite that column, so counting it would under-report the
  very number staff act on.
- **Books with zero copies are counted** (`booksWithoutCopies`), via `NOT EXISTS`
  rather than a `LEFT JOIN` with a null check. An inner join would silently drop
  them.
- **Fine sums use `COALESCE`**, because SQL `SUM` over zero rows is NULL rather
  than 0, and a library with no unpaid fines must report `0.00` instead of
  failing.

Role counts can exceed `totalUsers`: roles are many-to-many, so a head librarian
holding LIBRARIAN and ADMIN is counted in both. That is the correct answer to
"how many admins are there".

### Tests

```bash
mvn test    # 267 tests, H2 only, never touches MySQL
```

| Suite | Tests | Covers |
|---|---|---|
| `CosineSimilarityTest` | 12 | hand-computed values, symmetry, zero vectors, NaN guard, clamping |
| `TfIdfModelTest` | 18 | idf formula by hand, smoothing, unit length, length independence, document fields, profile centroid, cross-genre ordering |
| `BookSearchServiceTest` | 14 | sort whitelist, nested-path rejection, pagination validation, empty results |
| `RecommendationServiceTest` | 18 | strategy selection, exclusions, fallback with no fake score, caching, rebuild after catalogue change |
| `Phase3IntegrationTest` | 32 | search by every field, pagination metadata, filters, recommendations, analytics against real joins, role enforcement |
| `CatalogAdminIntegrationTest` | 21 | author/category endpoints and their role rules, delete-with-references guards, 405/415/enum error contract, OpenAPI document, role bootstrap |
| `CatalogReferenceServiceTest` | 13 | duplicate refusal, reference-count guards, model invalidation on rename, one grouped count query |
| `AnalyticsZeroDataTest` | 5 | every analytics endpoint against a completely empty library |
| `ReservationExpiryTest` | 20 | reported status, the inclusive boundary, rules that read live holds, analytics, the sweep |
| `SecurityRegressionTest` | 10 | expired / foreign-signature / wrong-issuer / unsigned tokens, suspended accounts, response hygiene |
| `SwaggerDisabledTest` | 3 | one flag removes both the docs and the permission that exposed them |
| `BookHierarchyTest` | 13 | polymorphic dispatch across subtypes, each policy, abstractness, encapsulation |
| `BookHierarchyIntegrationTest` | 18 | discriminator round-trip, polymorphic reload and queries, lending rules per subtype, backward-compatible API |
| Phase 1 + 2 suites | 57 | unchanged |

---

## Roadmap

- **Phase 4** - React + Vite + Tailwind frontend *(done)*
- **Phase 5** - JUnit/Mockito suites *(done)*, Swagger *(done)*, Flyway migrations, deployment

Flyway is the one genuinely outstanding item. `spring.jpa.hibernate.ddl-auto=update`
builds the schema from the entities, which is convenient but never drops or renames
a column - so the schema drifts from the entities over time and there is no
reviewable record of a change. Switching to `validate` plus versioned migrations is
what makes a schema change auditable and reversible.

---

## First run on an empty database

Two things must exist before the API can do anything, and neither can be created
through the API itself:

1. **The three roles.** Registration looks up the `MEMBER` role and fails if the
   row is missing. Until now they were inserted only by `data-dev.sql`, which the
   `dev` profile loads into H2 and the MySQL profile never runs - so a fresh
   MySQL schema could not accept a single sign-up.
2. **The first administrator.** `POST /api/admin/users` is the only way to create
   staff and it already requires ADMIN, so the first one is a chicken-and-egg
   problem.

`DataBootstrap` solves both at startup. Roles are inserted if missing, on every
start, idempotently. The administrator is created only when both variables below
are set **and** no administrator exists yet:

```powershell
$env:BOOTSTRAP_ADMIN_EMAIL    = "admin@your-library.example"
$env:BOOTSTRAP_ADMIN_PASSWORD = "choose-something-long"
mvn spring-boot:run
```

The log says what it did:

```
Bootstrapped missing role: ADMIN
Bootstrapped the first ADMIN account: admin@your-library.example.
  Sign in and change the password, then clear app.bootstrap.admin-password.
```

Sign in, then **clear `BOOTSTRAP_ADMIN_PASSWORD`**. Like `DB_PASSWORD` it has no
default and is never committed. Leaving the variables set on an established
system is harmless - the account already exists, so the step is skipped - but a
live password in the environment is a credential sitting somewhere it does not
need to be.

---

## Authors and categories

A book requires an `authorId` and a `categoryId`, and until now nothing could
produce either: authors and categories existed only in the H2 dev seed. On a real
MySQL database that made the catalogue unbuildable - every `POST /api/books`
failed with `AUTHOR_NOT_FOUND` and there was no endpoint to fix it.

| Method | Endpoint | Access |
|---|---|---|
| GET | `/api/authors`, `/api/authors/{id}` | any authenticated user |
| POST | `/api/authors` | LIBRARIAN, ADMIN |
| PUT | `/api/authors/{id}` | LIBRARIAN, ADMIN |
| DELETE | `/api/authors/{id}` | LIBRARIAN, ADMIN |
| GET | `/api/categories`, `/api/categories/{id}` | any authenticated user |
| POST | `/api/categories` | LIBRARIAN, ADMIN |
| PUT | `/api/categories/{id}` | LIBRARIAN, ADMIN |
| DELETE | `/api/categories/{id}` | LIBRARIAN, ADMIN |

Both listings carry a `bookCount`, computed with one grouped query rather than a
`COUNT` per row.

**Deleting is refused while a book still points at the record** (409
`AUTHOR_HAS_BOOKS` / `CATEGORY_HAS_BOOKS`). `Book.author` and `Book.category` are
non-null foreign keys, so the alternative is the database aborting the
transaction with an error no client can act on.

Creating, renaming or deleting either one publishes a `CatalogChangedEvent`,
because an author's name and a category's name are both part of the text every
book is indexed on for recommendations.

---

## API documentation

Swagger UI is at **http://localhost:8080/swagger-ui.html**; the raw OpenAPI 3
document is at `/v3/api-docs`.

springdoc derives the whole document from the annotations the controllers already
carry - no endpoint had to be annotated for it. The only thing declared by hand,
in `OpenApiConfig`, is the bearer scheme, which is what gives the page its
**Authorize** button: paste a token from `POST /api/auth/login` and every
protected call can be tried from the browser.

Turn it off for a public deployment with `SWAGGER_ENABLED=false`. A complete map
of the API surface is useful to an attacker as well as to a developer.

---

## Error contract

Every failure returns the same JSON shape, and every status code means what it
says. The handlers below exist specifically so that a client mistake is never
reported as a server fault:

| Situation | Status | `error` |
|---|---|---|
| Unknown path | 404 | `ENDPOINT_NOT_FOUND` |
| Known path, wrong verb | 405 + `Allow` header | `METHOD_NOT_ALLOWED` |
| Body sent as non-JSON | 415 | `UNSUPPORTED_MEDIA_TYPE` |
| Missing required query parameter | 400 | `MISSING_PARAMETER` |
| Unparseable body | 400 | `MALFORMED_REQUEST` |
| Value outside an enum | 400 | `INVALID_ENUM_VALUE` (names the field and the legal values) |
| Failed Bean Validation | 400 | `VALIDATION_FAILED` + `fieldErrors[]` |
| No / invalid token | 401 | `UNAUTHENTICATED` |
| Wrong credentials | 401 | `INVALID_CREDENTIALS` |
| Authenticated but not permitted | 403 | `ACCESS_DENIED` |
| Resource missing | 404 | `<RESOURCE>_NOT_FOUND` |
| Duplicate unique value | 409 | `<RESOURCE>_ALREADY_EXISTS` |
| Business rule refused it | 409 | rule-specific, e.g. `NO_COPY_AVAILABLE` |
| Database constraint refused it | 409 | `DATA_INTEGRITY_VIOLATION` |
| Genuinely unexpected | 500 | `INTERNAL_SERVER_ERROR` |

The last two are deliberately separate. A constraint violation is a *conflict* -
something is in use, or a value is taken - and telling the caller the server
broke would be both wrong and unactionable. The underlying database message is
logged but never returned: it names internal tables and constraints.

---

## Reservation expiry

A hold lapses by the calendar, and nothing writes to the row at the moment it
does. Storing `PENDING` therefore never meant "still waiting" on its own, and
reading it that way had consequences well beyond a wrong label:

- a lapsed hold blocked the member from ever reserving that title again, with
  no way to clear it from either side of the API;
- one lapsed hold made a title permanently un-renewable for everybody;
- `pendingReservations` counted every hold that had quietly run out, which is
  precisely the figure a librarian would act on.

**A reservation is live when `status = PENDING` and `expiryDate >= today`.**
Every rule and every counter evaluates that, so the system gives the same
answers whether or not anything has swept the table. `expiryDate` is the last
day the hold is good; it lapses the day after — the rule the response mapper
always applied, unchanged.

A nightly sweep (`library.reservation.expiry-sweep-cron`, default 00:15, Spring's
own scheduler) moves lapsed holds to `EXPIRED`. It is **housekeeping, not the
expiry mechanism**: it exists so the stored data stops disagreeing with what the
API reports, and so the EXPIRED count is real rather than derived. Set the cron
to `-` and nothing about the API's behaviour changes.

That ordering is deliberate. Building expiry on the scheduler instead would
leave a window — up to a day wide — in which the rules and the responses
disagreed, and would make the tests depend on when the suite happened to run.
`ReservationExpiryTest.analyticsAgreeBeforeAndAfterTheSweep()` asserts the
invariant directly: the sweep does real work and changes none of the reported
numbers.

Cancelling is judged on the same live/lapsed test rather than the stored column.
Otherwise it would succeed or fail depending on whether the sweep had run, and
on success would overwrite `EXPIRED` with `CANCELLED` — replacing what happened
(nobody collected it) with something that did not.

---

## Schema management: why `ddl-auto=update`

**This is a deliberate project choice, not an oversight.** Hibernate builds and
alters the schema from the entity classes at startup, and no migration tool is
installed.

What it does well here: the entities are the single source of truth, a new field
or index needs no second artefact, and the schema on a fresh database is correct
by construction. The three composite indexes added in this pass were created on
the real MySQL database by exactly this mechanism, and verified in the query
plans.

What it genuinely costs:

- it **never drops or renames** anything, so a removed field leaves its column
  behind and the schema drifts from the entities over time;
- there is **no reviewable record** of a change and **no way to roll one back**;
- it runs **automatically at startup**, so a careless entity edit reaches the
  database without anyone approving it.

Flyway is the right answer for a deployment where a bad migration costs real
data, and it is the one substantial item still open. It was not added in this
pass because nothing in the current behaviour is *incorrect* without it — the
cost is auditability and rollback, not correctness — and switching
`ddl-auto` to `validate` plus a baseline migration is a change to how the project
is operated, which is a decision to take deliberately rather than fold into a
hardening pass.

Until then, treat entity changes as schema changes: review them as such, and
check what Hibernate actually did against the running database afterwards.

---

## Indexes

Three composite indexes back queries that already existed, declared on the
entities so `ddl-auto=update` creates them:

| Index | Serves |
|---|---|
| `book_copies (book_id, status)` | the `FOR UPDATE` copy selection on every borrow, the reservation availability rule, and `?available=` in search |
| `borrowings (return_date, due_date)` | `findOverdue`, `countOverdue`, `countOpen` — the librarian dashboard and analytics overview |
| `reservations (status, expiry_date)` | every live/lapsed hold query and the expiry sweep |

The first is the one that matters most, and not only for speed: the borrow query
takes a `PESSIMISTIC_WRITE` lock, and a scan locks the rows it examines rather
than only those it returns. Indexing the pair narrows what the lock touches, so
members borrowing different titles contend less.

Everything else was already covered — MySQL indexes every foreign key, and the
unique constraints on `books.isbn`, `book_copies.accession_number`,
`categories.name`, `users.email`, `roles.name` and `fines.borrowing_id` are all
present. That last one is structural: one fine per loan, enforced by the
database rather than by hoping the service never runs twice.

`authors` deliberately has no unique constraint on the name — two different
people genuinely can share one — so the duplicate check lives in `AuthorService`
and answers 409.

---

## The catalogue item hierarchy

`Book` is abstract. A real library does not treat everything on its shelves the
same way, and the difference is not cosmetic - it decides whether an item can
leave the building, how long it may be kept, whether it may be renewed and what
it costs to be late.

| Type | Borrow | Reserve | Loan | Renewals | Fine/day |
|---|---|---|---|---|---|
| `GeneralBook` | yes | yes | 14 d *(config)* | 2 *(config)* | 5.00 *(config)* |
| `ReferenceBook` | **no** | **no** | — | — | — |
| `ShortLoanBook` | yes | yes | **3 d** | **0** | **15.00** (3 × base) |

`ReferenceBook` is the dictionaries, atlases and archive material that is always
on the shelf because nobody may take it away. Holds are refused along with
loans: a reservation is a queue for a loan, so queuing for something that can
never be lent would be a promise the system could not keep.

`ShortLoanBook` is course reserve and high-demand stock. When thirty students
need the same set text in the same fortnight, a standard two-week loan hands it
to the first two of them. All three levers move together, which is why this is a
type rather than a flag: a shorter loan without removing renewals just postpones
the problem, and neither works without a penalty that bites.

### Where the polymorphism actually lives

```java
// Book
public abstract LoanPolicy loanPolicy(LoanPolicy standard);
```

`BorrowingService` and `ReservationService` call it through a `Book` reference
and never learn which subtype answered. **There is no `instanceof` and no switch
on `item_type` anywhere in the service or controller layer** - grep for the
subclass names outside `entity/` and the only hits are comments. Adding a fourth
kind of material means adding a class, not editing a decision that lives
somewhere else.

Configuration still owns the baseline: the service builds `standard` from
`library.loan.*` and `library.fine.*`, and each item returns what it does with
those terms. Retuning `library.fine.per-day` still moves every collection,
because `ShortLoanBook` applies a multiplier rather than a literal.

### JPA strategy: `SINGLE_TABLE`, and why the alternative was unusable

`JOINED` is the tidier model on a blank database. It could not be adopted here:
the catalogue already held 29 titles, `ddl-auto=update` would have created the
child tables **empty**, and every existing book would then have had a parent row
with no child row - unloadable, with no migration tool in the project to backfill
them. The failure mode is the catalogue silently disappearing.

`SINGLE_TABLE` leaves `books` exactly as it was and adds one `item_type`
discriminator column. It also adds **no joins**, which is what keeps the search
Specifications, the TF-IDF indexing query and every analytics `GROUP BY`
generating the same SQL as before. The usual cost - subclass columns must be
nullable - is not being paid yet, because no subtype declares persistent state
of its own.

### Migration

The discriminator is declared `varchar(20) default 'GENERAL'`, so MySQL's
`ALTER TABLE ADD COLUMN` backfills every existing row as it adds it. Verified on
the real database: 29 rows in, 29 rows out, all `GENERAL`, zero NULLs.
`DataBootstrap` repeats the backfill defensively at startup with a native
`UPDATE`, because a NULL discriminator is a row Hibernate cannot turn back into
an object and the symptom would be missing titles rather than a startup error.

### API compatibility

`BookRequest.itemType` is **optional** and defaults to `GENERAL`, so every
payload written before the hierarchy existed - including every call the React
client makes today - still works untouched. `BookResponse` gained `itemType`,
`borrowable`, `loanPeriodDays` and `maxRenewals` **beside** the existing fields,
never in place of them; the client ignores what it does not read. The frontend
was not modified and rebuilds to byte-identical assets.

The item type is **fixed once catalogued**: JPA writes the discriminator on
insert and never updates it, so a request that changes it is refused with
`ITEM_TYPE_IMMUTABLE` rather than silently ignored. Reclassifying means
withdrawing the record and cataloguing it again.
