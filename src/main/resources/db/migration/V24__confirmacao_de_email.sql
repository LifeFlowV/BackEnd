-- Cadastros que ainda esperam a confirmação do e-mail. A conta só nasce em app_user quando a pessoa abre o link
-- e digita a senha que escolheu; contas que já existem não mudam. Guarda só o hash (SHA-256) do token.
-- Para um e-mail que já tem conta a linha fica sem nome e sem senha, já marcada como usada: serve só para
-- contar as mensagens enviadas a esse endereço.
CREATE TABLE pending_signup (
    id            UUID         PRIMARY KEY,
    email         VARCHAR(254) NOT NULL,
    name          VARCHAR(120),
    password_hash VARCHAR(100),
    token_hash    VARCHAR(64)  NOT NULL UNIQUE,
    created_at    TIMESTAMPTZ  NOT NULL,
    expires_at    TIMESTAMPTZ  NOT NULL,
    used_at       TIMESTAMPTZ
);
CREATE INDEX idx_pending_signup_email ON pending_signup (email, created_at);
CREATE INDEX idx_pending_signup_created ON pending_signup (created_at);

-- Mesmo bloqueio da V6: sem acesso direto pela Data API; somente o backend acessa.
ALTER TABLE public.pending_signup ENABLE ROW LEVEL SECURITY;
