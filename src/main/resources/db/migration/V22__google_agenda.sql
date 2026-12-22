-- Sincronização com o Google Agenda. Somente tabelas novas (não altera dados existentes).

CREATE TABLE google_connection (
    id              UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID          NOT NULL UNIQUE REFERENCES app_user (id) ON DELETE CASCADE,
    account_email   VARCHAR(320),
    refresh_token   VARCHAR(2048),                 -- cifrado; nulo = desconectado
    last_sync_at    TIMESTAMPTZ,
    last_error      VARCHAR(300),
    needs_reconnect BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version         BIGINT        NOT NULL DEFAULT 0
);

-- Liga um compromisso do app a um evento do Google. Sem chave estrangeira em event_id de propósito:
-- é a linha que sobra que mostra que o compromisso foi apagado aqui.
CREATE TABLE google_link (
    id              UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID          NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    event_id        UUID          NOT NULL,
    occurrence_date DATE,                          -- em eventos que se repetem, cada data tem a própria ligação
    google_event_id VARCHAR(1024) NOT NULL,
    origin          VARCHAR(8)    NOT NULL CHECK (origin IN ('APP', 'GOOGLE')),
    ignored         BOOLEAN       NOT NULL DEFAULT FALSE, -- não sincroniza mais, nem volta a importar
    event_date      DATE          NOT NULL,
    snapshot        TEXT          NOT NULL,        -- como o compromisso estava na última sincronização
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version         BIGINT        NOT NULL DEFAULT 0,
    UNIQUE (user_id, google_event_id)
);

-- Mesmo bloqueio da V6: sem acesso direto pela Data API; somente o backend acessa.
ALTER TABLE public.google_connection ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.google_link ENABLE ROW LEVEL SECURITY;
