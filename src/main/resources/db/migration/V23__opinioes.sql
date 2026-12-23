-- Opiniões enviadas pelo botão "Enviar opinião". Somente uma tabela nova (não altera dados existentes).

CREATE TABLE feedback (
    id         UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID          NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    message    VARCHAR(2000) NOT NULL,
    page       VARCHAR(200),              -- tela em que a pessoa estava, ajuda a achar o problema
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version    BIGINT        NOT NULL DEFAULT 0
);
CREATE INDEX ix_feedback_user ON feedback (user_id);

-- Mesmo bloqueio da V6: sem acesso direto pela Data API; somente o backend acessa.
ALTER TABLE public.feedback ENABLE ROW LEVEL SECURITY;
