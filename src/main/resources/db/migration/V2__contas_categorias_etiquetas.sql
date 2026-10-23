-- Fase 2: contas, categorias (com subcategorias) e etiquetas. Tudo pertence a um usuário.

CREATE TABLE account (
    id              UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID          NOT NULL REFERENCES app_user (id),
    name            VARCHAR(80)   NOT NULL,
    type            VARCHAR(20)   NOT NULL CHECK (type IN ('CHECKING', 'SAVINGS', 'DIGITAL', 'CASH', 'INVESTMENT', 'OTHER')),
    institution     VARCHAR(80),
    opening_balance NUMERIC(15, 2) NOT NULL DEFAULT 0,
    opening_date    DATE          NOT NULL,
    archived        BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version         BIGINT        NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_account_user_name ON account (user_id, lower(name));

CREATE TABLE category (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID         NOT NULL REFERENCES app_user (id),
    parent_id   UUID         REFERENCES category (id) ON DELETE RESTRICT,
    name        VARCHAR(80)  NOT NULL,
    description VARCHAR(255),
    type        VARCHAR(10)  NOT NULL CHECK (type IN ('INCOME', 'EXPENSE', 'BOTH')),
    color       VARCHAR(7),
    icon        VARCHAR(40),
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version     BIGINT       NOT NULL DEFAULT 0,
    CHECK (parent_id IS NULL OR parent_id <> id)
);
-- Nome único entre irmãos (mesmo pai). "Manutenção" pode existir em Moradia e em Transporte.
CREATE UNIQUE INDEX uq_category_sibling_name
    ON category (user_id, COALESCE(parent_id, '00000000-0000-0000-0000-000000000000'::uuid), lower(name));
CREATE INDEX ix_category_parent ON category (parent_id);

CREATE TABLE tag (
    id         UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID        NOT NULL REFERENCES app_user (id),
    name       VARCHAR(40) NOT NULL,
    color      VARCHAR(7),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version    BIGINT      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_tag_user_name ON tag (user_id, lower(name));
