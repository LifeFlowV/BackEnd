-- Fase 3: formas de pagamento, transações e etiquetas de transação.

CREATE TABLE payment_method (
    id         UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID        NOT NULL REFERENCES app_user (id),
    name       VARCHAR(60) NOT NULL,
    kind       VARCHAR(20) NOT NULL CHECK (kind IN ('CASH','PIX','DEBIT_CARD','CREDIT_CARD','BOLETO','BANK_TRANSFER','AUTO_DEBIT','DIGITAL_WALLET','OTHER')),
    active     BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    version    BIGINT      NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_payment_method_user_name ON payment_method (user_id, lower(name));

CREATE TABLE financial_transaction (
    id                UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID           NOT NULL REFERENCES app_user (id),
    type              VARCHAR(12)    NOT NULL CHECK (type IN ('INCOME','EXPENSE','TRANSFER_IN','TRANSFER_OUT')),
    description       VARCHAR(120)   NOT NULL,
    amount            NUMERIC(15, 2) NOT NULL CHECK (amount > 0),
    competence_date   DATE           NOT NULL,
    due_date          DATE,
    settled_date      DATE,
    status            VARCHAR(10)    NOT NULL CHECK (status IN ('PLANNED','SETTLED','CANCELED')),
    account_id        UUID           NOT NULL REFERENCES account (id),
    category_id       UUID           REFERENCES category (id),
    payment_method_id UUID           REFERENCES payment_method (id),
    notes             VARCHAR(500),
    transfer_group_id UUID,
    reversal_of_id    UUID           REFERENCES financial_transaction (id),
    reversed          BOOLEAN        NOT NULL DEFAULT FALSE,
    source_type       VARCHAR(20)    CHECK (source_type IN ('DEBT_PAYMENT','INVOICE_PAYMENT','RECURRING')),
    source_id         UUID,
    source_ref        DATE,
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version           BIGINT         NOT NULL DEFAULT 0,
    CHECK ((status = 'SETTLED') = (settled_date IS NOT NULL))
);
CREATE INDEX ix_fintx_user_competence ON financial_transaction (user_id, competence_date);
CREATE INDEX ix_fintx_account_settled ON financial_transaction (account_id, status, settled_date);
CREATE INDEX ix_fintx_group ON financial_transaction (transfer_group_id);
-- Idempotência: uma ocorrência recorrente só pode virar transação uma vez.
CREATE UNIQUE INDEX uq_fintx_recurring ON financial_transaction (source_type, source_id, source_ref) WHERE source_type = 'RECURRING';

CREATE TABLE transaction_tag (
    transaction_id UUID NOT NULL REFERENCES financial_transaction (id) ON DELETE CASCADE,
    tag_id         UUID NOT NULL REFERENCES tag (id) ON DELETE CASCADE,
    PRIMARY KEY (transaction_id, tag_id)
);
