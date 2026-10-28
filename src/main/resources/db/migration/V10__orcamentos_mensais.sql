CREATE TABLE monthly_budget (
    id            UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id       UUID           NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    category_id   UUID           NOT NULL REFERENCES category (id) ON DELETE RESTRICT,
    month         VARCHAR(7)     NOT NULL CHECK (month ~ '^\d{4}-(0[1-9]|1[0-2])$'),
    limit_amount  NUMERIC(15, 2) NOT NULL CHECK (limit_amount > 0),
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version       BIGINT         NOT NULL DEFAULT 0,
    UNIQUE (user_id, category_id, month)
);
CREATE INDEX ix_monthly_budget_user_month ON monthly_budget (user_id, month);
