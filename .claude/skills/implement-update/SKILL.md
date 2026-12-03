---
name: implement-update
description: Implement a change to the Issue Tracker backend (new feature, endpoint, entity, schema change, bug fix or refactoring) at senior Java developer quality, followed by tests and a mandatory code review. Use whenever asked to add, change, fix or refactor backend code.
---

# Implement an update

Write the code a senior Java developer would be willing to maintain for years. Follow the steps in order; the review and the checks at the end are not optional.

## 1. Understand and clarify

- Read `CLAUDE.md`, the code you will touch and its callers, the tables in `V1__init.sql`, and for anything the frontend calls, the matching function in `../IssueTrackerSite/src/api`.
- Ask about everything unclear and wait. Do not guess.
- Implement only what was requested. Suggest further work, do not build it.
- Before a larger change, give a short plan (files, endpoints, schema changes, frontend implications) and wait for approval.
- Note which tests pass before you change anything.

## 2. Write the code

**Design**
- Controllers handle HTTP, services hold rules, repositories query. Requests and responses are DTO records; entities never leave the service layer.
- One responsibility per class and method. Reuse the existing utils, exceptions and security helpers before writing new ones; no copied logic.
- The simplest design that meets the request: no speculative interfaces, options or layers.

**Java and Spring**
- Constructor injection, `final` fields, immutable data, records where they fit.
- Clear names; short methods with early returns; comments explain why, not what.
- No raw types, no `null` collections, `Optional` only as a return type, no `Optional.get()` without a check.
- Named constants instead of unexplained literals, defined once.
- No mutable static state; singletons that hold state are thread-safe.
- Lombok on entities without `@Data` (generated `equals`, `hashCode` and `toString` are unsafe there).

**Readability and code quality** (the code is read far more often than it is written)
- Imports: every class used is imported at the top of the file. Never write a fully qualified name inside code, and not in a query string either (JPQL `select new a.b.C(...)`): use an interface projection with aliases, or another construct that needs no class name. If two classes share a simple name, rename ours instead of qualifying one of them. No wildcard imports, no unused imports.
- Names say what a thing is or does (`membership`, `requireActive`), not how (`data`, `tmp`, `handle`). A boolean reads like a question (`isActive`, `hasPermission`). Avoid abbreviations and one-letter names, except short loop or lambda variables and JPQL aliases.
- A method does one thing at one level of detail. Prefer early returns over nesting deeper than two levels. Split a method when it needs a comment to explain its parts, or when it no longer fits on one screen.
- No magic numbers or repeated string literals: a named constant, defined once, near its use.
- Comments and Javadoc explain why and state the contract (what a caller may rely on, what is thrown); they never repeat the code. Remove comments that have become untrue.
- Order members the same way in every class: constants, fields, constructors, public methods, then private helpers in the order they are called.
- One blank line between methods and between logical blocks; no commented-out code, no `TODO` without a reason; no debug output.
- Prefer the simplest construct: records for data, `List.of`/streams only where they read better than a loop, `Optional` chains no longer than two calls.
- Ternary operator: always on three lines, the condition first, then `? value` and `: value` each on its own line, indented one level (8 spaces) deeper than the statement. Never a one-line ternary, and no ternary nested in another or inside a lambda or call argument (extract a variable instead).
- Keep the style of the surrounding code; do not reformat lines you did not change.

**Robustness**
- Validate all input on the server; limits match the frontend `utils/limits.ts`.
- Every workspace-owned query carries the workspace id; check permission before reading or writing; take the user from the token.
- Put `@Transactional` where one business operation starts and ends. Let constraints and atomic statements settle races, not check-then-act.
- Side effects such as mail happen after commit.
- Expected failures throw a `BusinessException` subclass, faults a `TechnicalException` subclass, mapped in `ApiExceptionHandler`. Never swallow an exception.
- Never log or expose passwords, tokens or personal data; a DTO with a secret overrides `toString`.
- `DateUtils.now()` for time.
- A schema change goes into the migration (see CLAUDE.md for whether `V1` is still editable) and the entities; say that the local database must be recreated.
- Do not add a dependency without asking.

Keep the user's manual edits, and match the style of the surrounding code.

## 3. Test

- Add or update integration tests for the new behaviour and its failure paths (bad input, no permission, other workspace).
- Run `.\mvnw.cmd test`. All tests must pass with no new compiler warnings.
- If the tests cannot run (for example no database), say so. Never report unrun tests as passed.

## 4. Review (mandatory)

Run the `java-code-review` skill on every file this update touched.

- Fix every confirmed Blocker and Major finding that belongs to the update, and Minor ones that are cheap and safe.
- If a fix needs a decision, changes behaviour beyond the request or touches the schema or API contract, ask first.
- Do not fix older problems the review finds; report them.
- After fixes, run the tests again and review the fixed code once more. If findings remain after two rounds, stop and report them.

## 5. Finish

- Update `CLAUDE.md` if layout, commands, rules or the endpoint table changed.
- Report: what changed, test results, review findings (fixed, left open and why), frontend and database implications, suggestions.
- Do not commit unless asked. Commit messages follow the attribution rules of the session.
