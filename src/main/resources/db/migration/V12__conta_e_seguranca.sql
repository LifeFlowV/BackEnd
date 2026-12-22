-- Recuperação de senha e reforço do acesso aos dados.

-- Links de redefinição de senha. Guarda só o hash (SHA-256) do token: quem ler a tabela não consegue usá-lo.
CREATE TABLE password_reset_token (
    id         UUID         PRIMARY KEY,
    user_id    UUID         NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    token_hash VARCHAR(64)  NOT NULL UNIQUE,
    created_at TIMESTAMPTZ  NOT NULL,
    expires_at TIMESTAMPTZ  NOT NULL,
    used_at    TIMESTAMPTZ
);
CREATE INDEX idx_password_reset_token_user ON password_reset_token (user_id, created_at);
CREATE INDEX idx_password_reset_token_created ON password_reset_token (created_at);

-- O nome principal da sessão é o e-mail, que pode ter até 254 caracteres (com 100, o cadastro falhava).
ALTER TABLE spring_session ALTER COLUMN principal_name TYPE VARCHAR(254);

-- Liga RLS (sem políticas) em toda tabela da aplicação, inclusive as criadas depois da V6.
DO $$
DECLARE t RECORD;
BEGIN
    FOR t IN SELECT tablename FROM pg_tables
             WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'
    LOOP
        EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY', t.tablename);
    END LOOP;
END $$;

-- Somente o backend (dono das tabelas) acessa o banco. Tira dos papéis públicos da Data API do Supabase
-- o acesso às tabelas atuais (inclusive flyway_schema_history) e às que forem criadas daqui em diante.
-- Em um PostgreSQL sem esses papéis (local ou testes), não faz nada.
DO $$
DECLARE r TEXT;
BEGIN
    FOREACH r IN ARRAY ARRAY['anon', 'authenticated']
    LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r) THEN
            EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA public FROM %I', r);
            EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM %I', r);
            EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES FROM %I', r);
            EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM %I', r);
        END IF;
    END LOOP;
END $$;
