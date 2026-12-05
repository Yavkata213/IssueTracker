# Workspace Task & Issue Tracker - Backend

Java / Spring Boot backend of a multi-tenant task and issue tracker: REST API, PostgreSQL, JWT authentication.
This repo is the backend only. The frontend is a separate React + TypeScript project at `../IssueTrackerSite`.
It calls this backend for accounts; the rest still runs against its in-memory mock API, which the backend has to replace without the pages changing.

## Working rules

- When something is unclear, ask questions and wait for the answers before implementing, so everything is clarified up front. Do not guess.
- Only implement what is described in the request. Do not add features, endpoints or options on your own.
- Keep manual corrections I make to files. Never overwrite or "tidy" them.
- Before a larger change, give feedback or a short plan first and wait for my answer. Mention frontend implications when a change affects an endpoint, a payload or the schema.
- Do not read or commit secrets (`application-local.yaml`, credentials or token files).
- Build shared pieces (utils, error handling, security checks) once and reuse them.
- Code changes follow the `implement-update` skill (`.claude/skills/implement-update/SKILL.md`), which ends with a review by the `java-code-review` skill.

## Stack

- Java 25, Spring Boot 4 (Web MVC, Data JPA, Security, Validation, Mail), Maven wrapper (`mvnw`; no global Maven)
- PostgreSQL 13+ (installed locally; managed with DataGrip), Flyway for migrations
- Log4j2 (Spring's default Logback is excluded), Lombok

Commands (PowerShell, from the project root):

```
.\mvnw.cmd compile
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

The application needs the database `issue_tracker`, the tests need `issue_tracker_test` (emptied on every run).
Both are owned by the role `issue_tracker`; `db-setup.local.sql` (gitignored) creates them. `db-seed.local.sql` (gitignored) fills `issue_tracker` with demo accounts, workspaces, sections and issues: run it in DataGrip after the app has migrated (again after every schema wipe; it can be run repeatedly). Update it when the schema changes. The password and
the JWT signing key are in `application-local.yaml`. Tests run with the profiles `local,test` (set in `pom.xml`).

## Layout

Base package `me.yavor.issuetracker`:

| Package | Content |
|---|---|
| `utils.exceptions` | `BaseException`, business and technical exceptions, `ExceptionLogger` |
| `utils.threading` | `EnhancedThread`, `LockManager`, `LockedExecutor` |
| `utils.general` | `DateUtils` |
| `data.enums` | All enums of the application, such as `TokenPurpose` and `ErrorCode` |
| `data.entities.<area>` | JPA entities (scanned by `ProjectConfiguration`); areas `account`, `workspace`, `section`, `issue` |
| `data.repositories.<area>` | Spring Data repositories (enabled by `ProjectConfiguration`) |
| `data.dtos.<area>` | Request and response records; `data.dtos.error` is the error body |
| `data.services.<feature>` | Controller and service(s) of a feature: `auth`, `account`, `mail`, `workspace`, `section`, `issue`, `audit` (audit log writer); `security` holds the filter chain and JWT beans, refresh cookie, token hashing and rate limiter; its `properties` sub-package has the `@ConfigurationProperties` records of accounts, limits and tokens |
| `web` | `ApiExceptionHandler` |

Logging is configured in `src/main/resources/log4j2.xml`: console and daily files in `./logs`.

## Using the utils

- **Configuration:** settings go in `application.yaml` and are read through typed `@ConfigurationProperties` records; secrets go in `application-local.yaml` (gitignored) or environment variables.
- **Exceptions:** throw a `BusinessException` subclass for an expected failure caused by the request (logged at INFO) and a `TechnicalException` subclass for a fault of the system (logged at ERROR). Log with `ExceptionLogger.logException`. `ApiExceptionHandler` maps `InvalidInputException` (400, with field), `UnauthenticatedException` (401), `ForbiddenException` (403), `ResourceNotFoundException` (404) and `TooManyRequestsException` (429); a new kind gets its mapping there.
- **Logging:** use a Log4j2 logger per class (`LogManager.getLogger(...)`). Never log passwords, tokens, or personal data. Every error reaches the log files: `ApiExceptionHandler` and `SecurityErrorHandler` log refused requests (one INFO line without request content or stack trace), `EnhancedThread` logs everything its task throws, and a default handler in `IssueTrackerApplication` covers other threads.
- **Threads:** run background work in an `EnhancedThread`, never in a plain `Thread`.
- **Concurrency:** see [Locking](#locking).
- **Time:** `DateUtils.now()` is UTC. Never call `LocalDateTime.now()` without a zone.

## Locking

`utils.threading.LockManager` makes work on the same object run one request after another; other objects are not affected. Services never call it: they inject `utils.threading.LockedExecutor`, the only class that uses the lock manager. It locks, runs the work and completes the lock in a `finally`, so that order is written once.

**When:** an operation reads an object and then changes it based on what it read, and another request could change that object in between. A single atomic SQL statement (`consume`, `markUsed`, the login attempt upsert) needs no lock for itself.

**How:**

```java
lockedExecutor.runInTransaction(User.class, userId, () -> change(userId));   // reads again, then writes
```

| Method | Use |
|---|---|
| `executeInTransaction` / `runInTransaction` | the work is one transaction; the lock is released after the commit |
| `execute` / `run` | the work must not be one transaction (a wrong-password counter has to stay saved); the work may open its own transactions |

`execute` and `executeInTransaction` return the result of the work, `run` and `runInTransaction` do not. Several ids or classes in one request are not supported yet: extend `LockedExecutor` when the first operation needs them (for example moving an issue between two sections), do not call `LockManager` from a service.

Rules:

1. The lock is taken **before** the transaction starts and completed **after** it ended; `LockedExecutor` does this. Never lock inside a `@Transactional` method: the commit would come after the lock is free, and a waiting request would hold a database connection.
2. Read the data **under the lock**. A value read before it (to learn the id, for example) may be outdated.
3. The object being changed is the lock: sections lock the section, issues the issue, accounts the user. A change takes the lock of the object it changes, not of a parent (an issue edit does not lock its workspace, or all edits of a workspace would queue). When one request needs several classes, they are always taken in the order Workspace, Section, Issue.
4. Everyone who changes an object uses the **same class and key**, or they do not exclude each other.
5. Pass all ids of one class in one call (they are taken in a fixed order). Code that locks several classes always takes them in the same order, so two requests cannot block each other.
6. A thread may lock what it already holds, and completes it once per lock. Only the holding thread can complete a lock.
7. A refusal that must keep its database changes returns a result from the transaction and throws after it (see `SessionService.refresh`): an exception inside a `TransactionTemplate` rolls back.
8. Do not wait for another request or another thread that needs the same lock while holding it.

Waiting is limited to 10 seconds; then a `LockTimeoutException` is thrown (HTTP 409), and nothing of that call stays locked.

Keys used for accounts:

| Operation | Key (`User.class`) |
|---|---|
| Sign-in, refresh, sign-out, password reset, email confirmation | user id |
| Workspace creation | user id |
| Workspace settings, roles, role assignment (`Workspace.class`) | workspace id |
| Section creation (`Workspace.class`) | workspace id |
| Section settings, section roles, section members, statuses, categories, creating an issue (`Section.class`) | section id |
| Editing, moving and completing an issue (`Issue.class`) | issue id |
| Pinning a section | none (one atomic `insert ... on conflict do nothing`) |
| Sign-up, resend of the confirmation | normalised email |
| Sign-in with an unknown email (same timing as an account) | normalised email |

The id and email keys do not exclude each other. The lock works for **one application instance** only and does not cover changes made directly in the database; several instances need database row locks instead.

## Database

- `src/main/resources/db/migration/V1__init.sql` is the source of truth for tables, field names and rules (`../IssueTrackerSite/docs/schema.sql` is a copy: update it when this file changes). Its header lists everything Java must validate: read it before writing a service.
- Flyway runs the migrations. Until something is deployed there is only `V1__init.sql`, edited in place. In development (`app.database.rebuild-on-migration-change`, set under the `local` profile in `application.yaml`) a changed, already applied migration empties the local database and migrates again at start (`DevelopmentMigrationStrategy`; only for a database on this machine; a new `V2` is applied and keeps the data). The database itself is created once with `db-setup.local.sql`; the tests clean `issue_tracker_test` on their own. Once there is data worth keeping, freeze `V1` and add `V2` onwards.
- Hibernate never changes tables: `ddl-auto: validate`.
- Timestamps are plain `timestamp` holding UTC. Entities use `LocalDateTime` from `DateUtils.now()`, passed through unchanged (`hibernate.type.java_time_use_direct_jdbc`). Do **not** set `hibernate.jdbc.time_zone`: it shifts the values. Defaults use `now() AT TIME ZONE 'utc'`. `issues.due_date` is a `date`.
- Ids are UUIDv7 (`@UuidGenerator(style = VERSION_7)`).
- `citext` and database enum columns need `columnDefinition` (enums also `@JdbcTypeCode(SqlTypes.NAMED_ENUM)`). Compare emails normalised to lower case.

## Tenant isolation

Shared schema; every workspace-owned table carries `workspace_id`.

1. Every query filters by workspace (`@TenantId` or `findByIdAndWorkspaceId`). Never load a row by its bare id.
2. Services check that linked rows belong to the same workspace (and section).
3. Row-level security in the schema is an optional safety net.

A row of another workspace is reported as not found.

## API contract with the frontend

The mock in `../IssueTrackerSite/src/api` is the specification: each function documents its endpoint, permission and validation in a comment, and `../IssueTrackerSite/src/types/index.ts` gives the response shapes (camelCase JSON).

| Area | Frontend file | Endpoints |
|---|---|---|
| Accounts (built) | `auth.ts` | `/auth/sign-in`, `/auth/refresh`, `/auth/sign-out`, `/auth/sign-up`, `/auth/verify-email...`, `/auth/password-reset...`, `GET /me` |
| Invitations | `invitations.ts` | `/workspaces/{id}/invitations...`, `/invitations/{token}...`, `/me/invitations...` |
| Audit log | (no frontend page yet) | `GET /workspaces/{id}/audit-log?before=&limit=` (built): newest first, needs `workspace.sections.audit.view`, `{entries, nextBefore}` |
| Workspaces | `workspaces.ts`, `workspace.ts` | Built: `POST /workspaces`, `GET /workspaces`, `GET /workspaces/{id}/settings`, `PATCH /workspaces/{id}` (name, slug, default role, `removeLogo`; a logo upload waits for file storage), `POST /workspaces/{id}/roles`, `PUT` and `DELETE .../roles/{roleId}`, `GET .../members?search&roleId&sectionId&status&sort&page&size` (paged members table; no invited rows, section roles filled in, `lastActiveAt` is never written yet) |
| Role members | `roleMembers.ts` | Built: `GET .../roles/{roleId}/members`, `GET .../roles/{roleId}/member-candidates?search=`, `PUT .../members/{userId}/role` with `{roleId}`, `DELETE .../roles/{roleId}/members/{userId}` (back to the default role) |
| Sections (built) | `index.ts`, `settings.ts` | Under `/workspaces/{id}/sections`: `GET` (sections the user sees, with `pinned` and `roleName`), `POST` (name, key, icon, description; creator gets the section role Admin), `GET /by-key/{key}/settings` (an old key resolves too; carries seeing a section needs no permission of its own), `PATCH /{sectionId}`, `PUT` and `DELETE /{sectionId}/pin`, `POST` and `PUT` and `DELETE /{sectionId}/roles[/{roleId}]`, `GET /{sectionId}/roles/{roleId}/members`, `GET /{sectionId}/member-candidates?search=`, `POST /{sectionId}/members` with `{userId, roleId}`, `DELETE /{sectionId}/members/{userId}`. Section creation is audited in the workspace log (`section.created`), everything else in `section_audit_log`. Access rules live in `SectionAccess`. `POST/PUT/DELETE /{sectionId}/categories[/{categoryId}]` (delete removes the category from issues), `POST/PUT/DELETE /{sectionId}/statuses[/{statusId}]` and `PUT /{sectionId}/statuses/order` with `{orderedStatusIds}` (a status with issues cannot be deleted; no default status: an issue starts in the status whose + button created it). The settings carry `categories` with `issueCount`; statuses are managed from the board (slice 3), not from the settings page. No section deletion. |
| Board and issues (built) | `index.ts`, `issues.ts` | Under `/workspaces/{id}`: `GET /sections/by-key/{key}/board` (statuses, categories, members, all issues), `GET /issues/by-key/{key}` (issue page; `comments`, `attachments`, `activity` are empty until slice 4), `POST /sections/{sectionId}/issues` with `{statusId, title}` (the issue starts in that status, at the end of its column; audited as `issue.created`), `PATCH /sections/{sectionId}/issues/{issueId}` (only the given fields; absent = unchanged, `null` clears description, effort and due date; `issue.edit` for content, `issue.move` for the status, `issue.assign.*` for assignees; assigning writes `assignment_events`), `PATCH .../issues/{issueId}/board-position` with `{statusId, boardPosition}`, `PUT` and `DELETE .../issues/{issueId}/completion`. Descriptions are checked by `RichTextCheck` (known nodes and marks, http/https/mailto links, no pictures until attachments exist). No issue deletion, attachments, comments or version history yet. |
| Comments and attachments | `issues.ts` | comments, attachments (not built) |

All paths are under `/api`. The frontend (`src/api/http.ts`, `serverSession.ts`) forwards `/api` to port 8080 through the Vite dev server, keeps the access token in memory and calls `POST /api/auth/refresh` one at a time, because a refresh token works once.

Errors: 401 not signed in, 403 forbidden, 404 not found, 400/422 invalid input (with the name of the field when one field is at fault), 409 for a lost uniqueness race. Messages must be safe to show to the user. ISO timestamps are sent with a trailing `Z`.

## Authentication

- Accounts are global: one per email, usable in every workspace. No workspace owns credentials.
- Sign-up creates an account that cannot sign in until the emailed link confirms the address. Confirming needs the account's password too (`POST /api/auth/verify-email/{token}` with `{password}`; wrong ones count towards the sign-in lock), so nobody can register another person's address and wait for the click. Accepting an invitation also confirms it. Confirmation links last 24 hours, reset links 1 hour, invitations 7 days; all single use; only token hashes are stored.
- Sign-up, resend and password reset give the same answer for known and unknown emails.
- Five wrong passwords lock an email for 15 minutes (also for unknown emails); limit per IP too. Sign-up needs rate limits and probably a CAPTCHA.
- Passwords: 10 to 72 characters with an uppercase letter, a lowercase letter, a digit and a special symbol (`AccountInput.requireStrongPassword`, checked on sign-up, reset and invitations; sign-in does not check strength, so older passwords keep working; the frontend's `checkPassword` in `utils/accounts.ts` must match). Hashed with bcrypt or argon2.
- Sessions: a 15-minute JWT access token (HS256, `sub` = user id) in the response, sent back as `Authorization: Bearer`; a 30-day refresh token in an httpOnly, SameSite=Strict cookie limited to `/api/auth`, stored hashed and replaced on every use. A used token that comes back revokes the session. A password reset revokes every session.
- Everything under `/api/auth` is public; every other path needs a token. Take the user id from the verified token only.
- Emails go to `./mail-outbox` locally (gitignored) and over SMTP once `spring.mail.host` is set.
- Link lifetimes and the sign-in lock are set under `app.accounts`, rate limits under `app.limits` in `application.yaml`; the numbers above are the defaults. The frontend states the link lifetimes in its own texts (`ForgotPasswordPage`, `SignUpPage`), so change both together.
- Rate limits per IP are in memory (one instance). Behind a proxy, forwarded headers must be configured or every request has the proxy address.
- Emailed links are never returned by the API.

## Authorization and product rules

- Roles are workspace-wide, with scope WORKSPACE or SECTION; each grants permissions from a fixed catalog. The keys must match `../IssueTrackerSite/src/utils/permissions.ts`. The backend is the real enforcement.
- Input limits must match `../IssueTrackerSite/src/utils/limits.ts`.
- Effort is stored and sent in hours; the frontend shows and parses it as weeks, days and hours (8 h = 1 d, 5 d = 1 w; `utils/effort.ts`). No backend rule depends on the units.
- Creating a workspace also creates, in one transaction, the roles Owner (all workspace permissions, system role) and Member (only `workspace.sections.view`, the default role), the owner's membership and an audit entry. No section: people create sections. At most 5 owned workspaces per account.
- Section roles belong to one section (`roles.section_id`); a new section gets a system role Member (`issue.create`, `issue.comment`, `issue.move`) as `default_role_id`. A person sees a section with `workspace.sections.view` or any role in the section (`section.view` does not exist; any role grants the view); without a section role they have the default role's permissions, an explicit role replaces them. `workspace.sections.edit` allows configuring every section, not issue work.
- The database enforces basic limits (lengths, not null, formats, ranges) with CHECK constraints; a violation (SQLSTATE 23514, 23502, 22001) becomes a 400 in `ApiExceptionHandler`. Services still validate with clear messages.
- The Owner role cannot be changed, deleted or handed out. A section keeps at least one member who can manage roles. "View members" is granted with any other member permission.
- Issue ids are section key + per-section number (`IT-152`). Moving an issue to another section gives it a new number. Old section keys keep resolving.
- No status state machine. "Done" (`completed_at`, `completed_by`) is a flag separate from status.
- Descriptions are editor JSON (never HTML): validate node types and links. Attachments: allow-listed types (no SVG or HTML), 10 MB, check the real content, download through short-lived signed URLs.
- Every state-changing request writes an audit log entry in the same transaction (`AuditLogService`). It holds general facts only: who, what, which object, when, plus short changed values in `details`; never long user content (descriptions, comments: their version history is a separate feature, built with issues) and never personal data. The client address is stored but not returned. Permission checks of workspace features go through `WorkspaceAccess.require` (non-member: 404, missing permission: 403).

## Conventions

- Controllers handle HTTP only; rules live in services; repositories only query.
- Name an injected object after its type (`userRepository`, `sessionService`, `lockManager`), not after what it holds (`users`).
- Enums go into `data.enums`, not next to the class that uses them.
- No nested classes: every class, record, interface and enum has its own file, package-private when only its package uses it. Test configuration may stay nested in its test.
- Repository interfaces extend `JpaRepository` and need no `@Repository`: `@EnableJpaRepositories` registers them.
- Constructor injection through Lombok `@RequiredArgsConstructor` on `final` fields; write a constructor by hand only when it does more than assign them.
- A DTO that carries a password or a token overrides `toString`.
- Integration tests (`src/test/java`) run against the real test database through MockMvc.
- Validate every input on the server, even if the frontend already did.
- DTOs for requests and responses; entities are not serialized.
