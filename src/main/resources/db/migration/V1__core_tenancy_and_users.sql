-- V1: организация (единое пространство данных), пользователи, семейные архивы (tree).
-- Данные живут в одном графе: видимость определяется кровным родством и грантами,
-- а tree -- группа для приглашений и членства.

CREATE TABLE organizations (
    org_id       SERIAL PRIMARY KEY,
    org_name     VARCHAR(255) NOT NULL UNIQUE,
    display_name VARCHAR(255),
    is_active    BOOLEAN NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    modified_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO organizations (org_id, org_name, display_name) VALUES (1, 'default', 'Default Organization');
SELECT setval('organizations_org_id_seq', 1);

CREATE TABLE app_user (
    user_id       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id        INTEGER NOT NULL REFERENCES organizations(org_id),
    email         VARCHAR(320) NOT NULL,
    display_name  VARCHAR(255),
    password_hash VARCHAR(255),
    locale        VARCHAR(10) NOT NULL DEFAULT 'ru',
    totp_secret   VARCHAR(255),
    totp_enabled  BOOLEAN NOT NULL DEFAULT FALSE,
    person_guid   UUID,
    is_active     BOOLEAN NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    modified_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (org_id, email)
);

CREATE TABLE oauth_identity (
    provider  VARCHAR(50)  NOT NULL,
    subject   VARCHAR(255) NOT NULL,
    user_id   UUID NOT NULL REFERENCES app_user(user_id) ON DELETE CASCADE,
    PRIMARY KEY (provider, subject)
);

CREATE TABLE family_tree (
    tree_id      SERIAL PRIMARY KEY,
    org_id       INTEGER NOT NULL REFERENCES organizations(org_id),
    tree_name    VARCHAR(255) NOT NULL,
    description  TEXT,
    is_active    BOOLEAN NOT NULL DEFAULT TRUE,
    created_by   UUID REFERENCES app_user(user_id),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (org_id, tree_name)
);

CREATE TABLE tree_member (
    tree_id    INTEGER NOT NULL REFERENCES family_tree(tree_id) ON DELETE CASCADE,
    user_id    UUID NOT NULL REFERENCES app_user(user_id) ON DELETE CASCADE,
    role       VARCHAR(20) NOT NULL CHECK (role IN ('OWNER', 'EDITOR', 'VIEWER')),
    joined_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (tree_id, user_id)
);

CREATE TABLE invitation (
    invitation_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tree_id       INTEGER NOT NULL REFERENCES family_tree(tree_id) ON DELETE CASCADE,
    token_hash    VARCHAR(128) NOT NULL UNIQUE,
    role          VARCHAR(20) NOT NULL CHECK (role IN ('EDITOR', 'VIEWER')),
    person_guid   UUID,
    max_uses      INTEGER NOT NULL DEFAULT 1,
    used_count    INTEGER NOT NULL DEFAULT 0,
    expires_at    TIMESTAMPTZ NOT NULL,
    created_by    UUID REFERENCES app_user(user_id),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    revoked_at    TIMESTAMPTZ
);
