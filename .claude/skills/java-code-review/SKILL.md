---
name: java-code-review
description: Senior Java developer review of backend code in this project (correctness, security, tenant isolation, transactions, consistency with CLAUDE.md, tests). Use after implementing an update (the implement-update skill requires it) or when asked to review Java changes in this repository.
---

# Java code review

Review as a senior Java developer who did not write the code and has to maintain it. Assume there is a defect and look for it. The review reports; it does not edit files.

## 1. Define the scope

- After an update: every file created, changed or deleted by that update.
- Otherwise: what the request names, or all uncommitted work.
- Find files with `git status --short --untracked-files=all` and `git diff`. `git diff` does not show untracked files: read those in full. If earlier work is still uncommitted, use the list of files the update touched, not the whole status output.
- State the scope in the report.

## 2. Read for context

Read `CLAUDE.md`, the changed files in full (not only the diff hunks), their callers, and what they rely on: the tables in `V1__init.sql`, the matching function in `../IssueTrackerSite/src/api`, `utils/limits.ts` and `utils/permissions.ts`. Do not open secret files.

## 3. Check

**Correctness**
- Does it do what was asked, completely and nothing extra?
- Null, empty, boundary and duplicate input; `Optional` misuse; wrong comparisons (`equals`, case of emails and keys).
- Concurrency: check-then-act races, shared mutable state in singletons, lost updates, single-use things used twice.
- Time: `DateUtils.now()` only; no zone shifts.

**Persistence and transactions**
- `@Transactional` is on a public method called through the proxy; boundaries are right; a thrown exception rolls back exactly what should be rolled back.
- Bulk and native queries: stale persistence context, `@Modifying`, affected-row count checked where it matters.
- N+1 queries, lazy loading outside a transaction (open-in-view is off), unbounded result sets, missing index for a new query.
- Entities match the schema (types, nullability, enum and `citext` definitions).

**Security**
- Every workspace-owned row is loaded with its workspace id; linked ids belong to the same workspace and section.
- The user comes from the verified token; permission is checked in the service before any read or write.
- All input validated on the server; no query built from strings; no mass assignment.
- No secrets or personal data in logs, exceptions, `toString` or responses; no information leak through differing answers or timing.
- State changes write an audit log entry (CLAUDE.md rule).

**API contract**
- Path, method, status codes, JSON shape and error body match the frontend mock. Flag every difference.

**Design and consistency**
- Layering: controllers handle HTTP, services hold rules, repositories query.
- Reuse of existing utils, exceptions and security helpers; no duplicated constants, messages or logic.
- Naming, package placement and style match the neighbouring code.
- Dead code, unused imports, misleading comments, over-engineering.
- Exceptions: right `BusinessException` / `TechnicalException` subclass, mapped in `ApiExceptionHandler`, never swallowed.
- `CLAUDE.md` and the yaml files still describe reality.

**Readability and code quality**
- Imports: no fully qualified class name inside code or query strings (JPQL `select new a.b.C(...)`); no wildcard or unused imports. Report each occurrence, also in files the update did not touch, as a pre-existing problem.
- Names that hide intent, abbreviations, booleans that do not read as a question, magic numbers and repeated literals.
- Methods that do more than one thing, nesting deeper than two levels, methods longer than a screen, duplicated logic.
- Comments that repeat the code or are no longer true, commented-out code, stray `TODO`s and debug output.
- A ternary that is not written on three lines (condition, `? value`, `: value`), or that is nested or sits inside a call argument or lambda.
- Inconsistent member order or style compared with the neighbouring classes.

**Tests**
- New behaviour and its failure paths (no permission, other workspace, bad input) are covered, and the assertions would fail if the behaviour broke.

## 4. Verify findings

For each candidate, trace the code until you can name the input or state that goes wrong. Drop what you cannot support; mark what you could not confirm as unconfirmed. Never report code as broken only because you would have written it differently.

## 5. Report

Most severe first. For each finding: severity, `file:line`, what goes wrong (concrete scenario), suggested fix.

| Severity | Meaning |
|---|---|
| Blocker | Security hole, data loss or corruption, does not compile, failing test |
| Major | Wrong behaviour, broken contract or project rule, race condition |
| Minor | Maintainability, duplication, naming, missing test of a side path |

Keep problems that existed before this update in a separate list. End with a verdict (`approve` or `changes needed`) and what was not checked. If nothing was found, say so; do not invent findings.
