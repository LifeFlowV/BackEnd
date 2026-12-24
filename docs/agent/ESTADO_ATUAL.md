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

## Custo estimado de eventos — 2026-12-22
- Base: backend `bb0d10f` (PR #3 mesclado), frontend `dcdb7df`. Linha de base reproduzida: 154 testes aprovados.
- Depois da entrega: 167 testes/21 suítes aprovados, zero falhas/erros, PostgreSQL 16 local descartável. Inclui isolamento entre usuários e duas requisições simultâneas de despesa (só uma é aceita).
- A V10 criou `monthly_budget` sem RLS e o Supabase confirma a tabela desprotegida em produção (consulta somente leitura em 2026-12-22). A V11 habilita a RLS; vale a partir da publicação.

## LF-003 — revalidação e correções em revisão
- Base main atual: backend `51f4b29`, após merge externo do PR #2; frontend permanece `dcdb7df`. Código funcional e instruções não mudaram desde a baseline.
- Reproduzidos dois defeitos: parcela zero planejada causa violação de CHECK/409 genérico (não é salva); dias nominais ajustados a meses curtos podem fazer vencimento coincidir com fechamento.
- Branch `fix/lifeflow-parcelas-ciclo-lf003`: validação prévia com 422/errors.installments e comparação das datas efetivas de vencimento/fechamento. Nenhuma migração ou reescrita de fatura existente.
- Antes: 12 casos novos, 7 falhas esperadas de reprodução. Depois: 29 testes focados e suíte completa de 154 testes/19 suítes aprovados, zero falhas/erros/ignorados, em PostgreSQL local isolado. Pagamentos parciais, quitação, saldo, limite e isolamento cobertos nos cenários descritos.
- Evidências e limites: [LF003_2026-10-30.md](LF003_2026-10-30.md). Código ainda sujeito à revisão do PR; não foi aplicado em produção.
- Pendências: LF-010 (explicação da distribuição de centavos no frontend), E2E local por navegador, avaliação separada de datas históricas se necessária e revisão ampla de concorrência/segurança. Não inferir saúde atual dos serviços publicados desta suíte.

## Backlog: segurança, dados da pessoa e execução local — 2026-12-22
- Base: `claude/versao-de-teste` (inclui V14, V15 e V20). Sem migração nova.
- 232 testes no backend, zero falhas, PostgreSQL 16 local; passos de "Execução local" do README repetidos em um banco vazio.
- No navegador, com o backend local: baixar os dados, senha errada, excluir a conta e tentar entrar de novo.
- Produção não foi acessada nem alterada. APK não foi testado em aparelho.

## Subida do servidor (2026-12-22)

O `Dockerfile` passou a extrair o jar, gravar um arquivo de classes (CDS) num treino sem banco e iniciar com `-XX:TieredStopAtLevel=1`. A variável `DB_INIT_FAIL_TIMEOUT` existe só para esse treino; não defina em produção.

Medido em contêiner local com 512 MB e Postgres na mesma máquina (não é o Render): pronto em 110 s contra 265 s com 0,1 CPU, 8,5 s contra 26 s com 1 CPU e 6 s contra 13 s com 2 CPU. Ainda não medido em produção. Isso não impede o Render gratuito de dormir depois de 15 minutos sem acessos.

## Segurança, 2026-12-23 (em PR)
Correções de D-016. Local, PostgreSQL 16 descartável: `mvn verify` aprovado; 12 fluxos de navegador aprovados; ataques repetidos contra o servidor local (bloqueio de conta, cadastro em massa, cota de e-mails, envios de 19 MB com `-Xmx128m`) sem sucesso. Nada publicado nem testado em produção.
