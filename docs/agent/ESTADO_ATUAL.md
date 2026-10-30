# Estado atual e evidências
Corte de referência: 2026-10-30. Revalidar a cada retomada; status de serviços pode mudar.

## Verificado por GitHub e arquivos da branch main
- Organização `LifeFlowV` tem `BackEnd` (privado, branch principal `main`) e `FrontEnd` (público, branch principal `main`).
- Backend possui `pom.xml` (Java 21, Spring Boot 3.3.5, Spring Data JPA, Spring Security, JDBC Session, PostgreSQL e Flyway), `render.yaml` e `Dockerfile`.
- `README.md` descreve API `/api`, orçamentos mensais, teste com PostgreSQL e publicação no Render.
- Frontend `LifeFlowV/FrontEnd` descreve React, TypeScript e Vite, com `vercel.json` para encaminhamento de `/api/*` ao backend do Render.
- Nenhum `AGENTS.md` estava na raiz do backend no levantamento inicial desta documentação.

## Informações de implantação verificadas anteriormente por conectores
- Render: serviço LifeFlow no workspace My Workspace, não suspenso, última implantação observada live com mensagem `Add monthly category budgets`, vinculada ao backend `LifeFlowV/BackEnd`, branch `main`.
- Vercel: projeto `lifeflow`, publicação de produção observada `READY`, domínio `lifeflow-six-sigma.vercel.app`. Consulta em 2026-10-30 confirmou projeto/domínio e latestDeployment READY, mas **não retornou metadados suficientes para confirmar o repositório Git de origem**.
- Supabase: projeto LifeFlow observado como `ACTIVE_HEALTHY` anteriormente.

Esses status são fotografias temporais, não garantia de disponibilidade atual.

## Não verificado / pendente no levantamento inicial (superado parcialmente abaixo)
- Fluxo completo usuário → frontend → backend → PostgreSQL em ambiente publicado. Páginas públicas não foram acessíveis no ambiente da verificação anterior.
- Vínculo explícito do projeto Vercel ao repositório `LifeFlowV/FrontEnd` por campo de integração Git no painel/API.
- Execução dos testes Maven, testes do frontend, migrações e segurança na versão atual.
- Correção, reaparecimento ou irrelevância dos bugs financeiros relatados em auditoria antiga: **não presumir defeitos presentes** sem reprodução na branch atual.
- Integridade dos dados e credenciais da produção: não acessar nem modificar sem autorização.

## Limites de atuação
Esta documentação não reinicia serviços, não faz deploy, não altera banco e não cria automação permanente. Anotar novas evidências com data, ambiente, comandos e resultado.

## Revalidação — baseline de 2026-10-30
- Backend avaliado em `65632d7`; frontend em `dcdb7df` (main em ambos). Detalhes, comandos e evidências: [BASELINE_2026-10-30.md](BASELINE_2026-10-30.md).
- Conector Vercel confirmou link GitHub LifeFlowV/FrontEnd e publicação production READY originada de main/dcdb7df. Conexão e branch publicada deixam de ser pendências. Campo de branch de produção para futuros deploys não exposto.
- Backend: 142 testes/18 suítes aprovados, zero falhas/erros/ignorados; compilação e pacote aprovados. Integrações Spring/MockMvc usaram PostgreSQL 18 local isolado. Flyway V1–V10 aplicadas com sucesso em banco vazio.
- Frontend: 25 testes/4 arquivos, typecheck e build aprovados; clone permanece sem alterações rastreadas.
- Produção não foi acessada por HTTP nem alterada. Render e Supabase não foram reconsultados nesta entrega; registros acima continuam históricos.
- Pendem E2E por navegador/HTTP e infraestrutura publicada, upgrade de migrações com dados existentes, LF-003 e revisão ampla de segurança/concorrência. Testes verdes não eliminam divergências entre expectativas existentes e regras desejadas.
- Instância PostgreSQL criada para a avaliação foi encerrada. Nenhum merge/deploy.
