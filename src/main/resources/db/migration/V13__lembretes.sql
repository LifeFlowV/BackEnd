-- Lembretes: somente tabelas novas (não altera dados existentes). Os lembretes em si são calculados a partir da
-- agenda e das contas; aqui ficam só as preferências e o que o usuário dispensou.
-- A V12 está reservada para a entrega de conta e segurança: integrar na ordem V11, V12, V13.

CREATE TABLE reminder_settings (
    user_id        UUID        PRIMARY KEY REFERENCES app_user (id) ON DELETE CASCADE,
    events_enabled BOOLEAN     NOT NULL,
    event_days     SMALLINT    NOT NULL CHECK (event_days BETWEEN 0 AND 30),
    tasks_enabled  BOOLEAN     NOT NULL,
    task_days      SMALLINT    NOT NULL CHECK (task_days BETWEEN 0 AND 30),
    bills_enabled  BOOLEAN     NOT NULL,
    bill_days      SMALLINT    NOT NULL CHECK (bill_days BETWEEN 0 AND 30),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE reminder_dismissal (
    user_id      UUID         NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    reminder_key VARCHAR(120) NOT NULL,
    item_date    DATE         NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, reminder_key)
);

-- Mesmo bloqueio da V6: sem acesso direto pela Data API; somente o backend acessa.
ALTER TABLE public.reminder_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.reminder_dismissal ENABLE ROW LEVEL SECURITY;
