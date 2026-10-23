-- Fase 4: cartões de crédito (compras, parcelas, faturas, pagamentos) e dívidas (parcelas, pagamentos).

CREATE TABLE credit_card (
    id                 UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id            UUID           NOT NULL REFERENCES app_user (id),
    name               VARCHAR(80)    NOT NULL,
    institution        VARCHAR(80),
    brand              VARCHAR(30),
    credit_limit       NUMERIC(15, 2) NOT NULL CHECK (credit_limit > 0),
    closing_day        SMALLINT       NOT NULL CHECK (closing_day BETWEEN 1 AND 31),
    due_day            SMALLINT       NOT NULL CHECK (due_day BETWEEN 1 AND 31),
    payment_account_id UUID           NOT NULL REFERENCES account (id),
    active             BOOLEAN        NOT NULL DEFAULT TRUE,
    notes              VARCHAR(500),
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version            BIGINT         NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uq_credit_card_user_name ON credit_card (user_id, lower(name));

CREATE TABLE card_invoice (
    id           UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      UUID        NOT NULL REFERENCES app_user (id),
    card_id      UUID        NOT NULL REFERENCES credit_card (id),
    closing_date DATE        NOT NULL,
    due_date     DATE        NOT NULL,
    paid_date    DATE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    version      BIGINT      NOT NULL DEFAULT 0,
    UNIQUE (card_id, closing_date)
);
CREATE INDEX ix_card_invoice_due ON card_invoice (user_id, due_date);

CREATE TABLE card_purchase (
    id                 UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id            UUID           NOT NULL REFERENCES app_user (id),
    card_id            UUID           NOT NULL REFERENCES credit_card (id),
    description        VARCHAR(120)   NOT NULL,
    total_amount       NUMERIC(15, 2) NOT NULL CHECK (total_amount > 0),
    installments_count SMALLINT       NOT NULL CHECK (installments_count BETWEEN 1 AND 120),
    purchase_date      DATE           NOT NULL,
    category_id        UUID           REFERENCES category (id),
    notes              VARCHAR(500),
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version            BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_card_purchase_card ON card_purchase (card_id);

CREATE TABLE card_installment (
    id          UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID           NOT NULL REFERENCES app_user (id),
    purchase_id UUID           NOT NULL REFERENCES card_purchase (id) ON DELETE CASCADE,
    invoice_id  UUID           NOT NULL REFERENCES card_invoice (id),
    number      SMALLINT       NOT NULL,
    amount      NUMERIC(15, 2) NOT NULL CHECK (amount > 0),
    paid_date   DATE,
    created_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version     BIGINT         NOT NULL DEFAULT 0,
    UNIQUE (purchase_id, number)
);
CREATE INDEX ix_card_installment_invoice ON card_installment (invoice_id);

CREATE TABLE invoice_payment (
    id             UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        UUID           NOT NULL REFERENCES app_user (id),
    invoice_id     UUID           NOT NULL REFERENCES card_invoice (id),
    account_id     UUID           NOT NULL REFERENCES account (id),
    amount         NUMERIC(15, 2) NOT NULL CHECK (amount > 0),
    paid_date      DATE           NOT NULL,
    transaction_id UUID           REFERENCES financial_transaction (id),
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version        BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_invoice_payment_invoice ON invoice_payment (invoice_id);

CREATE TABLE debt (
    id                UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID           NOT NULL REFERENCES app_user (id),
    name              VARCHAR(120)   NOT NULL,
    creditor          VARCHAR(120)   NOT NULL,
    category_id       UUID           REFERENCES category (id),
    description       VARCHAR(255),
    original_amount   NUMERIC(15, 2) NOT NULL CHECK (original_amount > 0),
    contract_date     DATE           NOT NULL,
    first_due_date    DATE           NOT NULL,
    installments_count SMALLINT      NOT NULL CHECK (installments_count BETWEEN 1 AND 480),
    interest_rate     NUMERIC(8, 4)  CHECK (interest_rate >= 0),
    penalty_rate      NUMERIC(8, 4)  CHECK (penalty_rate >= 0),
    payment_method_id UUID           REFERENCES payment_method (id),
    notes             VARCHAR(500),
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version           BIGINT         NOT NULL DEFAULT 0
);

CREATE TABLE debt_installment (
    id         UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID           NOT NULL REFERENCES app_user (id),
    debt_id    UUID           NOT NULL REFERENCES debt (id) ON DELETE CASCADE,
    number     SMALLINT       NOT NULL,
    principal  NUMERIC(15, 2) NOT NULL CHECK (principal >= 0),
    interest   NUMERIC(15, 2) NOT NULL DEFAULT 0 CHECK (interest >= 0),
    adjustment NUMERIC(15, 2) NOT NULL DEFAULT 0,   -- multas/encargos (+) e descontos (-)
    due_date   DATE           NOT NULL,
    created_at TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version    BIGINT         NOT NULL DEFAULT 0,
    UNIQUE (debt_id, number)
);
CREATE INDEX ix_debt_installment_due ON debt_installment (user_id, due_date);

CREATE TABLE debt_payment (
    id             UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        UUID           NOT NULL REFERENCES app_user (id),
    installment_id UUID           NOT NULL REFERENCES debt_installment (id),
    amount         NUMERIC(15, 2) NOT NULL CHECK (amount > 0),
    paid_date      DATE           NOT NULL,
    account_id     UUID           NOT NULL REFERENCES account (id),
    transaction_id UUID           REFERENCES financial_transaction (id),
    notes          VARCHAR(255),
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version        BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_debt_payment_installment ON debt_payment (installment_id);
