-- LF-004/LF-005: custo estimado e reserva financeira por evento. Somente tabelas novas (não altera dados existentes).

CREATE TABLE event_cost_item (
    id             UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        UUID           NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    event_id       UUID           NOT NULL REFERENCES event (id) ON DELETE CASCADE,
    description    VARCHAR(120)   NOT NULL,
    category_id    UUID           REFERENCES category (id) ON DELETE SET NULL,
    amount         NUMERIC(15, 2) NOT NULL CHECK (amount > 0),
    option_group   VARCHAR(60),                          -- itens do mesmo grupo são alternativas entre si
    selected       BOOLEAN        NOT NULL DEFAULT TRUE, -- só o escolhido de cada grupo entra na estimativa
    transaction_id UUID           REFERENCES financial_transaction (id) ON DELETE SET NULL,
    created_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version        BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_event_cost_item_user_event ON event_cost_item (user_id, event_id);

-- Reserva "virtual": separa dinheiro para o evento sem movimentar contas. Positivo guarda, negativo libera.
CREATE TABLE event_reserve_entry (
    id         UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID           NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    event_id   UUID           NOT NULL REFERENCES event (id) ON DELETE CASCADE,
    amount     NUMERIC(15, 2) NOT NULL CHECK (amount <> 0),
    entry_date DATE           NOT NULL,
    note       VARCHAR(120),
    created_at TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version    BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_event_reserve_entry_user_event ON event_reserve_entry (user_id, event_id);

-- Mesmo bloqueio da V6: sem acesso direto pela Data API; somente o backend acessa.
ALTER TABLE public.event_cost_item ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.event_reserve_entry ENABLE ROW LEVEL SECURITY;

-- A V10 criou monthly_budget sem esse bloqueio; o ALTER é inofensivo se a tabela já estiver protegida.
ALTER TABLE public.monthly_budget ENABLE ROW LEVEL SECURITY;
