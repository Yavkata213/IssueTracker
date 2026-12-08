-- =====================================================================
-- Workspace Task & Issue Tracker - database schema
-- PostgreSQL 13+ (one shared schema, multi-tenant by workspace_id)
--
-- Flyway migration V1 and the source of truth for tables and field names. Until
-- something is deployed this file is edited in place (then drop and recreate the
-- local database); afterwards changes go into V2 and later.
-- The frontend types (IssueTrackerSite/src/types/index.ts) follow it in camelCase.
-- Permission keys in the `permissions` seed data must match the keys in
-- IssueTrackerSite/src/utils/permissions.ts.
--
-- Time: every timestamp is a plain `timestamp` holding UTC. Java entities use
-- LocalDateTime from DateUtils.now() (UTC) and pass it through unchanged
-- (hibernate.type.java_time_use_direct_jdbc, no jdbc.time_zone), the defaults
-- use now() AT TIME ZONE 'utc', and the API sends ISO strings with a trailing "Z".
-- Dates without a time of day (issues.due_date) are plain `date`.
--
-- Accounts are GLOBAL: one account per email, usable in every workspace the
-- person belongs to. An account is created by signing up (it works only after the
-- emailed link confirmed the address) or by accepting an invitation (the link
-- itself confirms the address). A person without a workspace can create one or
-- join one they were invited to. A workspace never owns or manages credentials.
--
-- Tenant isolation, in three layers:
--   1. every workspace-owned table carries workspace_id and every query filters
--      by it (Hibernate 6 @TenantId, or findByIdAndWorkspaceId in the repositories)
--   2. the Java services validate links between rows (list below)
--   3. optional row-level security at the bottom, as a safety net
--
-- Kept in the database (cheap, and the last line of defence for any writer):
--   primary keys, plain foreign keys, NOT NULL, enums, business unique
--   constraints (races cannot be prevented in Java alone), simple CHECKs: text is not blank and
--   not longer than the limit of the frontend (IssueTrackerSite/src/utils/limits.ts), numbers
--   are in range, colours are #RRGGBB. Java checks the same limits first, to give a message
--   that names the field; a CHECK that fires anyway is answered with a plain HTTP 400.
--
-- Validated in the Java application, NOT in the database:
--   * a referenced row belongs to the same workspace (and the same section where
--     it says so): issues.status_id, issue_categories.category_id, section_members,
--     issue_assignees, comment replies, notifications, invitations, roles
--   * role scope: workspace_members and invitations use WORKSPACE roles,
--     section_members use SECTION roles OF THAT SECTION (roles.section_id),
--     role_permissions pairs a role and a permission of the same scope
--   * a section member is a member of the workspace; an issue assignee is a
--     member of the issue's section; a reply belongs to the same issue
--   * a section's new key is not an old_key of another section (section_key_history)
--   * the workspace owner has a workspace_members row with the Owner role; the Owner
--     role cannot be edited, deleted or handed out; workspaces.default_role_id points
--     to a WORKSPACE-scope role of the same workspace and that role cannot be deleted;
--     sections.default_role_id points to a role of that section and cannot be deleted either
--   * visibility: a person sees a section when they hold workspace.sections.view or are a
--     member with any role in it. Someone who sees a section without a section role
--     has the permissions of the section's default (Member) role there
--   * a section always keeps at least one member who can manage roles
--   * removing a workspace member also removes their section memberships and issue
--     assignments (no database cascade ties these together)
--   * invitations: the accepting account's email equals invitations.email; a PENDING
--     invitation with expires_at in the past counts as expired (see the table)
--   * sign-up: an unconfirmed account cannot sign in; every answer is the same whether the
--     email is new or taken (no probing); limits per email and per IP; at most 5 owned
--     workspaces per account
--   * attachments: allow-listed content types (no SVG, no HTML), the real content of the
--     file (not only the reported type), size limit per file
--   * permissions, section admin rules, workflow rules
-- Map unique-violation errors to HTTP 409, so a lost race looks like a normal conflict.
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS citext;

-- ---------------------------------------------------------------------
-- Enumerations
-- ---------------------------------------------------------------------
CREATE TYPE role_scope          AS ENUM ('WORKSPACE', 'SECTION');
-- DEACTIVATED: cannot use this workspace; their issues, comments and history stay.
CREATE TYPE member_status       AS ENUM ('ACTIVE', 'DEACTIVATED');
CREATE TYPE issue_priority      AS ENUM ('NONE', 'LOW', 'MEDIUM', 'HIGH', 'URGENT');
CREATE TYPE assignment_event    AS ENUM ('ASSIGNED', 'UNASSIGNED');
CREATE TYPE preset_view_type    AS ENUM ('BOARD', 'TABLE');
CREATE TYPE invitation_status   AS ENUM ('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED');
CREATE TYPE token_purpose       AS ENUM ('VERIFY_EMAIL', 'RESET_PASSWORD');
CREATE TYPE description_version_source AS ENUM ('IDLE', 'CLOSED', 'BEFORE_RESTORE');

-- =====================================================================
-- MAIN (global) TABLES
-- Ids are UUIDs. The application should generate them time-ordered (UUIDv7);
-- the default is only a fallback.
-- =====================================================================

CREATE TABLE users (
    id                  uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    email               citext      NOT NULL UNIQUE,   -- case-insensitive; also the sign-in name
    password_hash       text        NOT NULL,          -- bcrypt
    display_name        text        NOT NULL,
    avatar_url          text,
    is_active           boolean     NOT NULL DEFAULT true,   -- false = account closed everywhere; per-workspace access is workspace_members.status
    created_at          timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    last_login_at       timestamp,                     -- global; per-workspace activity is workspace_members.last_active_at
    -- NULL until the owner of the address opened the emailed link (sign-up), or set at creation
    -- when the account came from an invitation link. Sign-in is refused while it is NULL.
    email_verified_at   timestamp,
    CHECK (length(email) BETWEEN 3 AND 254),
    CHECK (password_hash <> ''),
    CHECK (btrim(display_name) <> '' AND length(display_name) <= 80),
    CHECK (length(avatar_url) <= 2048)
);

-- Links in emails: confirm the address after sign-up (valid 24 hours) and choose a new password
-- (valid 1 hour). Only the hash of the token is stored; a token works once. The page behind a
-- confirmation link asks for a click before it uses the token, because mail scanners open links.
-- Expired and used rows can be deleted by a scheduled job.
CREATE TABLE account_tokens (
    id          uuid           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid           NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    purpose     token_purpose  NOT NULL,
    token_hash  text           NOT NULL UNIQUE,   -- SHA-256 of the token; the UNIQUE index is the lookup
    expires_at  timestamp      NOT NULL,
    used_at     timestamp,
    created_at  timestamp      NOT NULL DEFAULT (now() AT TIME ZONE 'utc')
);

CREATE INDEX idx_account_tokens_user ON account_tokens (user_id, purpose);   -- withdrawing a user's open links

-- Refresh tokens: one row per issued token. A sign-in starts a session; every refresh uses up the
-- token and issues the next one of the same session. A used token that comes back means it was
-- copied: the whole session is revoked. Only the hash is stored.
CREATE TABLE refresh_tokens (
    id          uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    session_id  uuid        NOT NULL,
    token_hash  text        NOT NULL UNIQUE,   -- SHA-256 of the token; the UNIQUE index is the lookup
    expires_at  timestamp   NOT NULL,
    used_at     timestamp,
    revoked_at  timestamp,
    created_at  timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc')
);
CREATE INDEX idx_refresh_tokens_user    ON refresh_tokens (user_id);      -- password reset signs out everywhere
CREATE INDEX idx_refresh_tokens_session ON refresh_tokens (session_id);   -- sign-out and reuse revoke a session

-- Failed sign-ins per email, kept for emails without an account too, so the answer never reveals
-- which emails exist. 5 wrong passwords lock the email for 15 minutes. Per-IP limits are in the app.
CREATE TABLE login_attempts (
    email         citext      PRIMARY KEY,
    failed_count  integer     NOT NULL DEFAULT 0,
    locked_until  timestamp,
    updated_at    timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    CHECK (failed_count >= 0)
);

-- Created by the signed-in person (POST /workspaces), who becomes the owner. In ONE transaction the
-- backend also creates the two workspace roles Owner (every workspace permission) and Member (the
-- default role of new members: workspace.sections.view) and the owner's membership with the Owner
-- role. No section, status or section role exists yet: people create those themselves.
CREATE TABLE workspaces (
    id               uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    name             text        NOT NULL,
    -- Part of the workspace URL (<slug>.<domain>); changing it breaks old links. Reserved
    -- words (www, api, admin, ...) are refused by Java.
    slug             text        NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND length(slug) BETWEEN 3 AND 40),
    owner_id         uuid        NOT NULL REFERENCES users (id),
    logo_updated_at  timestamp,                        -- when the logo (table workspace_logos) was last set; null: no logo, the UI shows the first letter. Also the cache-busting version in the logo URL
    default_role_id  uuid,                             -- WORKSPACE-scope role of new members; the foreign key is added after `roles`
    created_at       timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    CHECK (btrim(name) <> '' AND length(name) <= 60)
);

-- The uploaded logo of a workspace: a square PNG or JPG of 128 to 4096 px and at most 2 MB (Java checks
-- the real content). At most one per workspace. Kept apart from `workspaces`, which is read often.
CREATE TABLE workspace_logos (
    workspace_id  uuid        PRIMARY KEY REFERENCES workspaces (id) ON DELETE CASCADE,
    content_type  text        NOT NULL CHECK (content_type IN ('image/png', 'image/jpeg')),
    content       bytea       NOT NULL,
    CHECK (length(content) BETWEEN 1 AND 2097152)
);

-- Permission catalog: seed data, one list for both scopes. The keys are part of the contract
-- with the frontend (src/utils/permissions.ts) and of the PermissionKey enum in Java.
-- `category` is the heading the role editor groups the permissions under; `sort_order` orders the
-- list inside a scope (categories appear in the order of their first permission).
CREATE TABLE permissions (
    id           uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    key          text        NOT NULL UNIQUE,   -- e.g. 'issue.edit', 'section.settings.edit', 'workspace.members.view'
    name         text        NOT NULL,          -- label in the role editor, e.g. 'Edit issues'
    scope        role_scope  NOT NULL,
    category     text        NOT NULL,          -- e.g. 'Issues', 'Users'
    sort_order   integer     NOT NULL,
    description  text,
    CHECK (key ~ '^[a-z]+(\.[a-z]+)+$' AND length(key) <= 60),
    CHECK (btrim(name) <> '' AND length(name) <= 80),
    CHECK (btrim(category) <> '' AND length(category) <= 40),
    CHECK (length(description) <= 300),
    UNIQUE (scope, sort_order)
);

-- Workspace permissions (roles of scope WORKSPACE: global, they apply in the whole workspace).
-- "View members" comes with every other workspace.members.* permission and "View all sections" with
-- every other workspace.sections.* permission; Java applies this when a role is saved.
INSERT INTO permissions (key, name, scope, category, sort_order, description) VALUES
    ('workspace.sections.view',        'View all sections',             'WORKSPACE', 'Sections',  1,  'See every section and its issues without being a member of it. Implied by every other section permission. Without a section role the person has the permissions of the section''s default role.'),
    ('workspace.sections.create',      'Create sections',               'WORKSPACE', 'Sections',  2,  'Create new sections, each with its own issues and roles.'),
    ('workspace.sections.edit',        'Edit any section',              'WORKSPACE', 'Sections',  3,  'Configure any section: settings, statuses, categories, roles and members. Does not allow working on issues.'),
    ('workspace.sections.delete',      'Delete sections',               'WORKSPACE', 'Sections',  4,  'Delete sections. Owners can restore them.'),
    ('workspace.sections.audit.view',  'View any section''s audit log', 'WORKSPACE', 'Sections',  5,  'Open the audit log of any section.'),
    ('workspace.members.view',         'View members',                  'WORKSPACE', 'Users',     6,  'See the member list with status and roles. Implied by every other user permission.'),
    ('workspace.members.create',       'Create users',                  'WORKSPACE', 'Users',     7,  'Create accounts and send invites or temporary passwords.'),
    ('workspace.members.edit',         'Edit users',                    'WORKSPACE', 'Users',     8,  'Change another person''s name and email.'),
    ('workspace.members.deactivate',   'Deactivate users',              'WORKSPACE', 'Users',     9,  'Deactivate and reactivate accounts. Their issues and comments stay.'),
    ('workspace.members.roles.assign', 'Assign roles',                  'WORKSPACE', 'Users',     10, 'Change the workspace role and the section roles of a member.'),
    ('workspace.members.invite',       'Invite users',                  'WORKSPACE', 'Users',     11, 'Invite people to the workspace by email.'),
    ('workspace.members.remove',       'Remove users',                  'WORKSPACE', 'Users',     12, 'Remove a member from the workspace.'),
    ('workspace.settings.edit',        'Edit workspace settings',       'WORKSPACE', 'Workspace', 13, 'Change the name, logo, URL and default role of the workspace.'),
    ('workspace.settings.roles',       'Manage workspace roles',        'WORKSPACE', 'Workspace', 14, 'Create, edit and delete workspace roles.');

-- Section permissions (roles of scope SECTION: every section has its own roles).
-- Seeing a section is not a permission: workspace.sections.view or any role in the section is enough.
INSERT INTO permissions (key, name, scope, category, sort_order, description) VALUES
    ('issue.create',              'Create issues',             'SECTION', 'Issues',                2,  'Create new issues in the section.'),
    ('issue.edit',                'Edit issues',               'SECTION', 'Issues',                3,  'Edit issue title, description and priority.'),
    ('issue.comment',             'Comment on issues',         'SECTION', 'Issues',                4,  'Add comments to issues.'),
    ('issue.move',                'Change issue status',       'SECTION', 'Issues',                5,  'Move issues between statuses.'),
    ('issue.assign.self',         'Assign issues to self',     'SECTION', 'Issues',                6,  'Assign unassigned issues to yourself.'),
    ('issue.assign.others',       'Assign issues to others',   'SECTION', 'Issues',                7,  'Assign issues to other members. Includes assigning to yourself.'),
    ('issue.delete',              'Delete issues',             'SECTION', 'Issues',                8,  'Delete issues. Admins can restore them.'),
    ('section.settings.edit',     'Edit section settings',     'SECTION', 'Section configuration', 9,  'Change the name, key, icon and description of the section.'),
    ('section.categories.manage', 'Manage categories',         'SECTION', 'Section configuration', 10, 'Create, edit, archive and delete categories.'),
    ('section.statuses.manage',   'Manage statuses',           'SECTION', 'Section configuration', 11, 'Create, reorder, rename, recolour and remove the statuses of the board.'),
    ('section.audit.view',        'View the audit log',        'SECTION', 'Section configuration', 12, 'Open the audit log of the section: who changed what, and when.'),
    ('section.members.manage',    'Manage members and roles',  'SECTION', 'Section members',       13, 'Edit the roles of the section and who has them.');

-- =====================================================================
-- WORKSPACE-SPECIFIC TABLES
-- =====================================================================

-- One table for workspace roles and section roles (scope column).
--   WORKSPACE roles are global: they belong to the workspace and apply in all of it.
--   SECTION roles are specific to one section (section_id): "Agent" of one section is a different
--   role from "Agent" of another, with its own permissions and members.
CREATE TABLE roles (
    id            uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id  uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    scope         role_scope  NOT NULL,
    section_id    uuid,                                  -- set for SECTION roles only; the foreign key is added after `sections`
    name          text        NOT NULL,
    description   text,
    is_system     boolean     NOT NULL DEFAULT false,   -- built-in (the Owner role, the Member role of a section): cannot be deleted
    created_at    timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    CHECK ((scope = 'WORKSPACE' AND section_id IS NULL) OR (scope = 'SECTION' AND section_id IS NOT NULL)),
    CHECK (btrim(name) <> '' AND length(name) <= 40),
    CHECK (length(description) <= 200)
);
-- name is unique among the workspace roles of a workspace and among the roles of a section, ignoring case
CREATE UNIQUE INDEX uq_roles_workspace_name ON roles (workspace_id, lower(name))  WHERE section_id IS NULL;
CREATE UNIQUE INDEX uq_roles_section_name   ON roles (section_id, lower(name))    WHERE section_id IS NOT NULL;

ALTER TABLE workspaces ADD FOREIGN KEY (default_role_id) REFERENCES roles (id);

-- Which permissions a role grants. Java checks that role and permission have the same scope,
-- and adds "workspace.members.view" whenever another workspace.members.* permission is granted.
CREATE TABLE role_permissions (
    role_id        uuid NOT NULL REFERENCES roles (id)       ON DELETE CASCADE,
    permission_id  uuid NOT NULL REFERENCES permissions (id) ON DELETE CASCADE,
    PRIMARY KEY (role_id, permission_id)
);

-- User <-> workspace link, carrying the workspace role (a WORKSPACE-scope role).
CREATE TABLE workspace_members (
    workspace_id    uuid          NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    user_id         uuid          NOT NULL REFERENCES users (id)      ON DELETE CASCADE,
    role_id         uuid          NOT NULL REFERENCES roles (id),     -- a role that still has members cannot be deleted
    status          member_status NOT NULL DEFAULT 'ACTIVE',
    joined_at       timestamp     NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    -- Last request in THIS workspace, updated by the backend (throttled, e.g. once a minute).
    -- Per workspace on purpose: users.last_login_at is global and would show an admin when
    -- the person was active elsewhere.
    last_active_at  timestamp,
    PRIMARY KEY (workspace_id, user_id)
);
CREATE INDEX idx_workspace_members_user ON workspace_members (user_id);   -- "my workspaces" after sign-in
CREATE INDEX idx_workspace_members_role ON workspace_members (role_id);   -- members per role; the check before a role is deleted

-- Sections. Settings (name, key, icon, description) are 1:1, so they live here.
-- UNIQUE (workspace_id, key) is also the lookup index for /sections/:key.
CREATE TABLE sections (
    id             uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id   uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    name           text        NOT NULL,
    key            text        NOT NULL CHECK (key ~ '^[A-Z]{2,5}$'),   -- unique per workspace; changing it renames issue ids
    icon           text        NOT NULL DEFAULT 'folder',   -- one of 24 Material icon names; validated against an allow-list in the app
    description    text,
    issue_counter  integer     NOT NULL DEFAULT 0,          -- last issue number handed out; take the next with UPDATE ... RETURNING
    -- The section's "Member" role, created with the section. Whoever can see the section but has no
    -- section role of their own has its permissions. Java: a SECTION role of this section; cannot be deleted.
    default_role_id uuid       REFERENCES roles (id),
    created_by     uuid        REFERENCES users (id) ON DELETE SET NULL,
    created_at     timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    updated_at     timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    UNIQUE (workspace_id, key),
    CHECK (btrim(name) <> '' AND length(name) <= 60),
    CHECK (length(description) <= 280),
    CHECK (btrim(icon) <> '' AND length(icon) <= 40),
    CHECK (issue_counter >= 0)
);

-- uq_roles_section_name (above) also serves the lookup of the roles of a section and this cascade.
ALTER TABLE roles ADD FOREIGN KEY (section_id) REFERENCES sections (id) ON DELETE CASCADE;

-- Old keys keep working: IT-152 -> new key resolves through this table. A row is added when a
-- key changes and removed when a section takes its old key back. Small table, so there is no
-- index on section_id (sections are deleted rarely).
CREATE TABLE section_key_history (
    workspace_id  uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    old_key       text        NOT NULL,
    section_id    uuid        NOT NULL REFERENCES sections (id)   ON DELETE CASCADE,
    changed_at    timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    PRIMARY KEY (workspace_id, old_key)
);

-- Section membership with a per-section role (a SECTION-scope role). People who hold a workspace
-- permission to see all sections need no row here.
CREATE TABLE section_members (
    workspace_id  uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    section_id    uuid        NOT NULL REFERENCES sections (id)   ON DELETE CASCADE,
    user_id       uuid        NOT NULL REFERENCES users (id)      ON DELETE CASCADE,
    role_id       uuid        NOT NULL REFERENCES roles (id),     -- a role that still has members cannot be deleted
    added_at      timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    PRIMARY KEY (section_id, user_id)
);
CREATE INDEX idx_section_members_user ON section_members (workspace_id, user_id);   -- sidebar: the sections of a user
CREATE INDEX idx_section_members_role ON section_members (role_id);                 -- "View members" of a role; the check before a role is deleted

-- Sections a person pinned to the top of their sidebar. Private to the person; Java checks that they can see the section.
CREATE TABLE section_pins (
    workspace_id  uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    section_id    uuid        NOT NULL REFERENCES sections (id)   ON DELETE CASCADE,
    user_id       uuid        NOT NULL REFERENCES users (id)      ON DELETE CASCADE,
    pinned_at     timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    PRIMARY KEY (section_id, user_id)
);
CREATE INDEX idx_section_pins_user ON section_pins (workspace_id, user_id);   -- sidebar: the pins of a user

-- Configurable statuses per section. No transition table: issues move freely.
CREATE TABLE statuses (
    id            uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id  uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    section_id    uuid        NOT NULL REFERENCES sections (id)   ON DELETE CASCADE,
    name          text        NOT NULL,
    color         text,                                -- #RRGGBB; the UI falls back to grey for anything else
    position      integer     NOT NULL,                -- column order on the board; a new issue starts in the status whose + button was used
    created_at    timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    CHECK (btrim(name) <> '' AND length(name) <= 40),
    CHECK (color ~ '^#[0-9A-Fa-f]{6}$'),
    CHECK (position >= 0)
);
-- name is unique per section, ignoring case ("Done" and "done" are the same status);
-- this index also serves every lookup of the statuses of a section
CREATE UNIQUE INDEX uq_statuses_name        ON statuses (section_id, lower(name));

CREATE TABLE categories (
    id            uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id  uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    section_id    uuid        NOT NULL REFERENCES sections (id)   ON DELETE CASCADE,
    name          text        NOT NULL,
    description   text,
    color         text,                                -- #RRGGBB, as for statuses
    show_on_cards boolean     NOT NULL DEFAULT true,   -- show the category chip on board cards
    is_archived   boolean     NOT NULL DEFAULT false,  -- hidden from new issues; existing issues keep it
    created_at    timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    CHECK (btrim(name) <> '' AND length(name) <= 40),
    CHECK (length(description) <= 200),
    CHECK (color ~ '^#[0-9A-Fa-f]{6}$')
);
-- name is unique per section, ignoring case; also serves every lookup of the categories of a section
CREATE UNIQUE INDEX uq_categories_name ON categories (section_id, lower(name));

CREATE TABLE issues (
    id                 uuid           PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id       uuid           NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    section_id         uuid           NOT NULL REFERENCES sections (id)   ON DELETE CASCADE,
    number             integer        NOT NULL,        -- shown as <section key>-<number>; moving an issue to another section gives it a new number
    title              text           NOT NULL,        -- at most 200 characters (checked in Java)
    description        jsonb,                          -- editor document (ProseMirror JSON, never HTML); images refer to attachments by id. Java validates node types and links
    status_id          uuid           NOT NULL REFERENCES statuses (id),   -- Java: must belong to the same section; a status that still has issues cannot be deleted
    priority           issue_priority NOT NULL DEFAULT 'NONE',
    effort_hours       numeric(6,2)   CHECK (effort_hours >= 0),
    due_date           date,
    -- Order inside a status column. A moved card gets the midpoint between its new neighbours
    -- (or last + 1000 at the end); renumber the column when the gap gets too small.
    board_position     numeric        NOT NULL DEFAULT 0,
    created_by         uuid           REFERENCES users (id) ON DELETE SET NULL,
    created_at         timestamp      NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    updated_at         timestamp      NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    -- "Done" flag: independent of status and never moves the issue ("Mark as complete" / "Reopen")
    completed_at       timestamp,
    completed_by       uuid           REFERENCES users (id) ON DELETE SET NULL,
    UNIQUE (section_id, number),                       -- also the lookup for /issues/IT-142
    CHECK (completed_at IS NOT NULL OR completed_by IS NULL),
    CHECK (number > 0),
    CHECK (btrim(title) <> '' AND length(title) <= 200),
    CHECK (effort_hours <= 999)
);
-- the board and the table view: all issues of a section, by column and order
CREATE INDEX idx_issues_board ON issues (section_id, status_id, board_position);

CREATE TABLE issue_categories (
    workspace_id  uuid NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    issue_id      uuid NOT NULL REFERENCES issues (id)     ON DELETE CASCADE,
    category_id   uuid NOT NULL REFERENCES categories (id) ON DELETE CASCADE,   -- Java: same section as the issue
    PRIMARY KEY (issue_id, category_id)
);
CREATE INDEX idx_issue_categories_category ON issue_categories (category_id);   -- issues per category; deleting a category

-- Current assignees (many per issue). Java: the user is a member of the issue's section.
CREATE TABLE issue_assignees (
    workspace_id  uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    issue_id      uuid        NOT NULL REFERENCES issues (id)     ON DELETE CASCADE,
    user_id       uuid        NOT NULL REFERENCES users (id)      ON DELETE CASCADE,
    assigned_by   uuid        REFERENCES users (id) ON DELETE SET NULL,
    assigned_at   timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    PRIMARY KEY (issue_id, user_id)
);
CREATE INDEX idx_issue_assignees_user ON issue_assignees (workspace_id, user_id);   -- "Assigned to me"

-- Append-only history behind the Activity log ("Maria K. was assigned by Andrey N."). Written in
-- the same transaction as the change to issue_assignees. user_id has no ON DELETE rule on
-- purpose: accounts are deactivated, not deleted, so the history stays complete.
CREATE TABLE assignment_events (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    workspace_id  uuid             NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    issue_id      uuid             NOT NULL REFERENCES issues (id)     ON DELETE CASCADE,
    user_id       uuid             NOT NULL REFERENCES users (id),            -- who was (un)assigned
    actor_id      uuid             REFERENCES users (id) ON DELETE SET NULL,  -- who did it
    event         assignment_event NOT NULL,
    created_at    timestamp        NOT NULL DEFAULT (now() AT TIME ZONE 'utc')
);
CREATE INDEX idx_assignment_events_issue ON assignment_events (issue_id, created_at DESC);

-- Comments are plain text (the UI shows them as text, never as markup). Replies are one level
-- deep: a reply to a reply is stored under the top-level comment. Only the author edits (edited_at) or deletes.
-- A top-level comment that has replies is not removed when deleted: Java sets deleted_at and clears the body
-- (the replies stay readable under "Comment deleted"); any other deleted comment is removed.
CREATE TABLE issue_comments (
    id                 uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id       uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    issue_id           uuid        NOT NULL REFERENCES issues (id)     ON DELETE CASCADE,
    author_id          uuid        REFERENCES users (id) ON DELETE SET NULL,
    parent_comment_id  uuid        REFERENCES issue_comments (id) ON DELETE CASCADE,   -- Java: same issue, and itself a top-level comment
    body               text        NOT NULL,       -- at most 5000 characters (checked in Java)
    created_at         timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    edited_at          timestamp,
    deleted_at         timestamp,
    CHECK ((deleted_at IS NULL AND btrim(body) <> '' AND length(body) <= 5000) OR (deleted_at IS NOT NULL AND body = ''))
);
CREATE INDEX idx_issue_comments_issue  ON issue_comments (issue_id, created_at);   -- the comment list of an issue
-- Needed by the ON DELETE CASCADE above: without it, deleting an issue with many comments
-- scans the table once per deleted comment.
CREATE INDEX idx_issue_comments_parent ON issue_comments (parent_comment_id) WHERE parent_comment_id IS NOT NULL;

-- Files of an issue. The bytes live in the database, in attachment_data (the next table), so a row
-- and its file are written, deleted and backed up together. Downloads go through the API (a
-- permission check, then the bytes), with Content-Disposition and X-Content-Type-Options: nosniff.
CREATE TABLE attachments (
    id             uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id   uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    issue_id       uuid        NOT NULL REFERENCES issues (id)     ON DELETE CASCADE,
    uploaded_by    uuid        REFERENCES users (id) ON DELETE SET NULL,
    file_name      text        NOT NULL,
    content_type   text        NOT NULL,           -- from the allow-list, checked against the real content
    size_bytes     bigint      NOT NULL CHECK (size_bytes BETWEEN 1 AND 10485760),   -- at most 10 MB
    -- true: an image shown inside the description (the document refers to it by id, in an
    -- `image` node with the attribute attachmentId); false: a file card above the text.
    -- Java deletes inline images the description no longer refers to when it is saved
    -- (only those older than a few minutes, so a picture that is still being inserted survives).
    is_inline      boolean     NOT NULL DEFAULT false,
    created_at     timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    CHECK (btrim(file_name) <> '' AND length(file_name) <= 255),
    CHECK (btrim(content_type) <> '' AND length(content_type) <= 255),
    CHECK (NOT is_inline OR content_type IN ('image/png', 'image/jpeg', 'image/gif', 'image/webp'))
);
CREATE INDEX idx_attachments_issue ON attachments (issue_id);

-- The bytes of an attachment, apart from its row so that listing the files of an issue never reads
-- them. Reached only through the attachment (Java loads the attachment first, with its workspace).
CREATE TABLE attachment_data (
    attachment_id  uuid  PRIMARY KEY REFERENCES attachments (id) ON DELETE CASCADE,
    workspace_id   uuid  NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    content        bytea NOT NULL,
    CHECK (length(content) BETWEEN 1 AND 10485760)
);

-- The live text of a description: the updates of the shared document (Yjs, binary), oldest first. Java
-- only stores and relays them (it cannot read them); a client joining gets all of them, and an editor
-- now and then replaces the old ones by one update holding the whole state (so the log stays short).
-- issues.description keeps the checked JSON copy that the REST API reads; Java validates that, never
-- these bytes. The log of an issue is capped (Java: 16 MB), an update is at most 1 MB.
CREATE TABLE issue_doc_updates (
    seq           bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    workspace_id  uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    issue_id      uuid        NOT NULL REFERENCES issues (id)     ON DELETE CASCADE,
    content       bytea       NOT NULL,
    created_at    timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    CHECK (length(content) BETWEEN 1 AND 1048576)
);
CREATE INDEX idx_issue_doc_updates_issue ON issue_doc_updates (issue_id, seq);

-- The version history of a description: a copy of the JSON text, saved by Java when people stopped typing (IDLE),
-- when the last editor left (CLOSED) and before a version is restored (BEFORE_RESTORE). Never written when the text
-- equals the newest version. attachment_ids lists the pictures the copy shows: they are kept while the version is.
-- Java deletes versions older than the retention (app.limits.description-version-retention).
CREATE TABLE issue_description_versions (
    id             uuid                       PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id   uuid                       NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    issue_id       uuid                       NOT NULL REFERENCES issues (id)     ON DELETE CASCADE,
    content        jsonb                      NOT NULL,
    attachment_ids uuid[]                     NOT NULL DEFAULT '{}',
    source         description_version_source NOT NULL,
    created_by     uuid                       REFERENCES users (id) ON DELETE SET NULL,
    created_at     timestamp                  NOT NULL DEFAULT (now() AT TIME ZONE 'utc')
);
CREATE INDEX idx_description_versions_issue ON issue_description_versions (issue_id, created_at DESC);
CREATE INDEX idx_description_versions_age   ON issue_description_versions (created_at);

-- Saved filters. Permissions are checked when a preset is opened, not stored here.
-- Preset names do not have to be unique.
CREATE TABLE presets (
    id            uuid             PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id  uuid             NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    owner_id      uuid             NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name          text             NOT NULL,
    filters       jsonb            NOT NULL DEFAULT '{}'::jsonb,   -- the filter state of the board; unknown keys are ignored
    view_type     preset_view_type NOT NULL DEFAULT 'BOARD',
    group_by      text,                                           -- e.g. 'status'; validated against an allow-list in Java
    share_token   uuid             NOT NULL DEFAULT gen_random_uuid() UNIQUE,   -- the share link; the UNIQUE index is its lookup
    created_at    timestamp        NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    updated_at    timestamp        NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    CHECK (btrim(name) <> '' AND length(name) <= 120),
    CHECK (length(group_by) <= 40)
);
CREATE INDEX idx_presets_owner ON presets (workspace_id, owner_id);   -- the preset list of a user

-- Inbox. NOTE: planned redesign, not built yet: an immutable `events` table (who did what to which
-- issue) plus `event_recipients` (event_id, user_id, read_at), so one event reaches many people and
-- the Activity log can reuse the events. Until then each notification is one row per recipient.
CREATE TABLE notifications (
    id            uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id  uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    user_id       uuid        NOT NULL REFERENCES users (id)      ON DELETE CASCADE,  -- recipient
    actor_id      uuid        REFERENCES users (id) ON DELETE SET NULL,
    type          text        NOT NULL,            -- 'ASSIGNED', 'COMMENTED', 'MENTIONED', ...
    issue_id      uuid        REFERENCES issues (id) ON DELETE CASCADE,   -- Java: same workspace
    payload       jsonb,
    read_at       timestamp,
    created_at    timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    CHECK (btrim(type) <> '' AND length(type) <= 50)
);
CREATE INDEX idx_notifications_inbox  ON notifications (user_id, workspace_id, created_at DESC);          -- the Inbox list
CREATE INDEX idx_notifications_unread ON notifications (user_id, workspace_id) WHERE read_at IS NULL;      -- the unread badge in the sidebar

-- Invitations: how people get into a workspace. The link in the email carries a random token;
-- only its hash is stored. The people who may invite (workspace.members.invite) never see the link.
-- Opening a link needs no sign-in and happens before a workspace is chosen, so this table is NOT
-- covered by row-level security below (look the token up with a privileged path).
CREATE TABLE invitations (
    id            uuid              PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id  uuid              NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    email         citext            NOT NULL,
    -- Java: a WORKSPACE-scope role of this workspace, never the Owner role. Deleting a role
    -- clears it on old (accepted or revoked) invitations; a PENDING one blocks the deletion.
    role_id       uuid              REFERENCES roles (id) ON DELETE SET NULL,
    invited_by    uuid              REFERENCES users (id) ON DELETE SET NULL,
    token_hash    text              NOT NULL UNIQUE,   -- SHA-256 of the token; the UNIQUE index is the lookup
    -- A link works for 7 days (expires_at). EXPIRED can be set by a cleanup job; until then treat
    -- PENDING with expires_at in the past as expired. "Send again" makes a new token and a new
    -- expires_at on the same row; inviting an address whose old invitation expired revokes it first.
    status        invitation_status NOT NULL DEFAULT 'PENDING',
    expires_at    timestamp         NOT NULL,
    created_at    timestamp         NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    accepted_at   timestamp,
    accepted_by   uuid              REFERENCES users (id) ON DELETE SET NULL,   -- Java: the account's email equals invitations.email
    CHECK (status <> 'PENDING' OR role_id IS NOT NULL),
    CHECK (length(email) BETWEEN 3 AND 254)
);
-- one open invitation per email and workspace
CREATE UNIQUE INDEX uq_invitations_pending ON invitations (workspace_id, email) WHERE status = 'PENDING';

-- ---------------------------------------------------------------------
-- Audit logs (kept separate: each has its own shape). Append-only: the application role gets
-- INSERT and SELECT only. Every state-changing request writes one entry in the same transaction.
-- ---------------------------------------------------------------------

-- Workspace-level events: members, roles, permissions, invitations, section create/delete, settings.
CREATE TABLE workspace_audit_log (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    workspace_id  uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    actor_id      uuid        REFERENCES users (id) ON DELETE SET NULL,
    action        text        NOT NULL,            -- 'workspace.updated', 'role.created', 'role.updated', 'role.deleted', 'member.role.changed', 'invitation.created', 'invitation.accepted', 'invitation.revoked'
    target_type   text        NOT NULL,            -- 'MEMBER', 'ROLE', 'SECTION', 'WORKSPACE', 'INVITATION'
    target_id     uuid,
    details       jsonb,
    ip_address    inet,
    created_at    timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    CHECK (btrim(action) <> '' AND length(action) <= 100),
    CHECK (btrim(target_type) <> '' AND length(target_type) <= 30)
);
CREATE INDEX idx_workspace_audit_log ON workspace_audit_log (workspace_id, id DESC);   -- the Audit log page (newest first, paged by id)

-- Section-level events: issue changes, status/category config, section settings and members.
CREATE TABLE section_audit_log (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    workspace_id  uuid        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    section_id    uuid        NOT NULL REFERENCES sections (id)   ON DELETE CASCADE,
    actor_id      uuid        REFERENCES users (id) ON DELETE SET NULL,
    action        text        NOT NULL,            -- 'section.updated', 'category.created', 'member.added', 'member.removed', 'issue.completed', 'status.renamed', ...
    entity_type   text        NOT NULL,            -- 'ISSUE', 'STATUS', 'CATEGORY', 'SECTION', 'MEMBER', 'ROLE'
    entity_id     uuid,
    issue_id      uuid,                            -- a plain value, not a foreign key, so the log survives issue deletion
    field         text,
    old_value     jsonb,
    new_value     jsonb,
    created_at    timestamp   NOT NULL DEFAULT (now() AT TIME ZONE 'utc'),
    CHECK (btrim(action) <> '' AND length(action) <= 100),
    CHECK (btrim(entity_type) <> '' AND length(entity_type) <= 30),
    CHECK (length(field) <= 60)
);
CREATE INDEX idx_section_audit_log ON section_audit_log (section_id, created_at DESC);   -- the section Audit log
-- (Add an index on issue_id when a page needs the history of one issue from this table.)

-- ---------------------------------------------------------------------
-- Optional second safety layer: row-level security.
-- Enable it once the Java app runs this at the start of every request transaction:
--     SELECT set_config('app.workspace_id', '<uuid>', true);
-- Requirements:
--   * the app connects with a normal login role (not the table owner, no BYPASSRLS)
--   * if the setting is missing the policy matches no rows (fails closed)
--   * NOT covered, on purpose: users, account_tokens, refresh_tokens, login_attempts, permissions, role_permissions
--     (no workspace_id), workspaces and workspace_members (read before a workspace is
--     chosen), invitations (opened by token without a workspace, see the table)
--   * RLS filters rows only; it does not check links between rows (see the Java list on top)
-- ---------------------------------------------------------------------
-- DO $$
-- DECLARE t text;
-- BEGIN
--   FOREACH t IN ARRAY ARRAY[
--     'roles', 'sections', 'section_key_history', 'section_members', 'statuses', 'categories',
--     'issues', 'issue_categories', 'issue_assignees', 'assignment_events', 'issue_comments',
--     'attachments', 'attachment_data', 'issue_doc_updates', 'issue_description_versions', 'presets', 'notifications',
--     'workspace_audit_log', 'section_audit_log'
--   ] LOOP
--     EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
--     EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
--     EXECUTE format(
--       'CREATE POLICY tenant_isolation ON %I
--          USING      (workspace_id = current_setting(''app.workspace_id'', true)::uuid)
--          WITH CHECK (workspace_id = current_setting(''app.workspace_id'', true)::uuid)', t);
--   END LOOP;
-- END $$;
