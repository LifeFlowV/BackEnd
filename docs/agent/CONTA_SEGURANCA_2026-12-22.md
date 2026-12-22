# Conta e segurança — 2026-12-22

Recuperação de senha e revisão de login e proteção dos dados. Sem merge nem deploy.

## Decisões
- **Link por e-mail, uso único, 30 minutos.** O banco guarda só o hash SHA-256. O token vai no fragmento da URL (`#token=`), que não é enviado a servidores nem aparece em logs.
- **Endereço do link fixo em `APP_BASE_URL`**, nunca tirado da requisição.
- **Brevo por HTTPS.** O plano gratuito do Render [bloqueia SMTP](https://render.com/changelog/free-web-services-will-no-longer-allow-outbound-traffic-to-smtp-ports). O Brevo aceita validar um remetente sem domínio próprio.
- **Resposta igual para e-mail com ou sem conta**, e envio fora da requisição.
- **Limites:** 3 e-mails por conta por hora, 100 por dia no total, 20 pedidos por origem por hora.
- **Login:** 5 erros por e-mail e origem (como antes) e 20 por e-mail somando as origens, porque o `X-Forwarded-For` pode ser forjado em acesso direto ao Render. Risco aceito: alguém pode bloquear uma conta por 15 minutos de propósito; redefinir a senha libera.
- **`spring.flyway.out-of-order=true`:** V11, V12 e V13 são de frentes paralelas; sem isso, publicar fora de ordem impediria o servidor de subir.
- **Spring Boot 3.3.5 → 3.5.16** (e springdoc 2.8.17), em commit separado.

## Achados da revisão
| Achado | Gravidade | Situação |
|---|---|---|
| `flyway_schema_history` e `monthly_budget` sem RLS e abertas aos papéis `anon`/`authenticated` do Supabase (leitura e escrita para quem tiver a chave pública do projeto). `monthly_budget` estava vazia em 2026-12-22 | Alta | V12 retira o acesso desses papéis, inclusive em tabelas futuras, e liga RLS |
| Demais 25 tabelas: RLS ligada e sem políticas | — | Protegidas |
| E-mail com mais de 100 caracteres derrubava o cadastro (erro 500) | Média | V12 |
| Trocar a senha não encerrava as outras sessões | Média | Corrigido |
| Bloqueio de login contornável trocando o `X-Forwarded-For` | Média | Corrigido |
| Senha atual podia ser testada sem limite numa sessão aberta | Baixa | Corrigido |
| Consultas e gravações filtradas pelo usuário da sessão | — | Revisadas; nada encontrado |
| Cadastro informa quando o e-mail já existe | Baixa | Mantido (exigiria confirmação por e-mail) |
| Cadastro sem limite de tentativas e sem confirmação de e-mail | Baixa | Pendente |
| Não há como excluir a conta nem baixar todos os dados (LGPD) | Produto | Pendente |

Em 2026-12-22, com autorização de Alisson, a RLS foi ligada direto no banco de produção em `flyway_schema_history` e `monthly_budget` (`ALTER TABLE ... ENABLE ROW LEVEL SECURITY`); o alerta de segurança do Supabase deixou de apontar erros. A retirada dos privilégios de `anon`/`authenticated` ainda depende da publicação da V12. Ligar RLS em `flyway_schema_history` **dentro de uma migração trava a subida** (testado), por isso a V12 não faz isso.

## Testes executados
- `mvn test` em PostgreSQL 16 local: 179 testes, sem falhas.
- Migração V10 → V12 num banco local com papéis `anon`/`authenticated` simulando o Supabase.
- No banco de produção houve consultas de leitura e a ativação de RLS descrita acima.
