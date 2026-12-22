-- Metas de economia: quanto a pessoa quer juntar e o que já separou. Somente tabelas novas (não altera dados existentes).

CREATE TABLE savings_goal (
    id            UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id       UUID           NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    name          VARCHAR(80)    NOT NULL,
    target_amount NUMERIC(15, 2) NOT NULL CHECK (target_amount > 0),
    target_date   DATE,
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version       BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_savings_goal_user ON savings_goal (user_id);

-- Como a reserva de eventos, é "virtual": separa dinheiro sem movimentar contas. Positivo guarda, negativo retira.
CREATE TABLE savings_goal_entry (
    id         UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID           NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    goal_id    UUID           NOT NULL REFERENCES savings_goal (id) ON DELETE CASCADE,
    amount     NUMERIC(15, 2) NOT NULL CHECK (amount <> 0),
    entry_date DATE           NOT NULL,
    note       VARCHAR(120),
    created_at TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version    BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_savings_goal_entry_user_goal ON savings_goal_entry (user_id, goal_id);

-- Mesmo bloqueio da V6: sem acesso direto pela Data API; somente o backend acessa.
ALTER TABLE public.savings_goal ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.savings_goal_entry ENABLE ROW LEVEL SECURITY;
