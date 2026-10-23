-- Fase 1: apenas a base de identidade. Todas as tabelas de negócio futuras terão user_id -> app_user(id).
CREATE TABLE app_user (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    email         VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    name          VARCHAR(120) NOT NULL,
    timezone      VARCHAR(60)  NOT NULL DEFAULT 'America/Sao_Paulo',
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version       BIGINT       NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX uq_app_user_email ON app_user (lower(email));
