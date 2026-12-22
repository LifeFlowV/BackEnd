-- Histórico das importações de extrato, para poder desfazer uma. Somente tabelas novas (não altera dados existentes).

CREATE TABLE statement_import (
    id            UUID        PRIMARY KEY,
    user_id       UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    account_id    UUID        NOT NULL REFERENCES account (id) ON DELETE CASCADE,
    created_count INT         NOT NULL,
    settled_count INT         NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_statement_import_user ON statement_import (user_id, created_at);

-- O que cada importação fez. A versão guardada diz se o lançamento foi alterado depois.
CREATE TABLE statement_import_item (
    import_id           UUID    NOT NULL REFERENCES statement_import (id) ON DELETE CASCADE,
    transaction_id      UUID    NOT NULL REFERENCES financial_transaction (id) ON DELETE CASCADE,
    settled_planned     BOOLEAN NOT NULL,          -- true: já existia como prevista; false: criado pela importação
    transaction_version BIGINT  NOT NULL,
    PRIMARY KEY (import_id, transaction_id)
);
CREATE INDEX ix_statement_import_item_tx ON statement_import_item (transaction_id);

-- Mesmo bloqueio da V6: sem acesso direto pela Data API; somente o backend acessa.
ALTER TABLE public.statement_import ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.statement_import_item ENABLE ROW LEVEL SECURITY;
