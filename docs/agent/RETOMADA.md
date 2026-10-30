# Guia de retomada do LifeFlow
Atualizado em 2026-10-30.

## Como iniciar uma nova sessão (inclusive após conversa por voz)
1. Abra `LifeFlowV/BackEnd` e leia `AGENTS.md`, `README.md` e todos os documentos de `docs/agent/`.
2. Verifique branches, PRs e commits recentes no backend e no frontend organizacional `LifeFlowV/FrontEnd`.
3. Reavalie a última evidência em `ESTADO_ATUAL.md`; confirme antes de tratar status de serviços ou bugs como atuais.
4. Resuma objetivo, mudanças recentes, riscos e a menor próxima entrega para o usuário.
5. Ao executar trabalho, atualize backlog, decisões e estado com fatos e testes, além desta página.

## Última entrega: LF-001 + LF-002
Baseline executada em 2026-10-30, branch documental `docs/lifeflow-baseline-20261030`, base backend `65632d7`, frontend `dcdb7df`.
- Vercel lifeflow: link GitHub LifeFlowV/FrontEnd; publicação production READY em main/dcdb7df.
- Backend: 142 testes/18 suítes aprovados, pacote aprovado, Flyway V1–V10 em PostgreSQL local isolado.
- Frontend: 25 testes/4 arquivos, typecheck e build aprovados.
- Evidências, comandos, mudanças recentes e limites: [BASELINE_2026-10-30.md](BASELINE_2026-10-30.md).
- Integração backend testada via MockMvc; E2E navegador/HTTP publicado não executado. Nenhuma alteração de produção, merge ou deploy.

## Próxima entrega recomendada
**LF-003: revalidar casos financeiros históricos com dados locais descartáveis.**
1. Conferir o PR desta baseline e revalidar commits antes de continuar.
2. Ler InstallmentPlannerTest: o teste cujo nome diz não gerar parcela zero espera 0,00 na segunda parcela. Não concluir automaticamente que existe bug; confirmar a regra de produto e reproduzir no fluxo persistido.
3. Testar fechamento/vencimento de faturas, meses curtos, parcelas de centavos e pagamento parcial, verificando totais e isolamento por usuário.
4. Registrar reproduções, resultados e eventual proposta de correção em branch/PR; não alterar produção.
5. Manter pendente E2E frontend → API → banco em ambiente descartável; não confundir baseline automatizada com teste de produção.
6. Após essa revisão, discutir e especificar LF-004, planejamento antecipado de eventos, antes de codificar.

## Contexto da visão
LifeFlow combina finanças e calendário para prever despesas futuras. Caso exemplo: hackathon em duas semanas, com estimativa e reserva para alimentação, hospedagem e transporte, incluindo alternativa de aplicativo. Investimentos e integração com bancos permanecem fora do escopo imediato.

## Modelo de passagem de bastão
- Data/branch/commit:
- Objetivo da sessão:
- Alterações feitas e links:
- Testes realmente executados e resultados:
- Decisões aceitas / propostas:
- Pendências e riscos:
- Próxima ação específica:

Não prometer acompanhamento em segundo plano nem memória automática de todas as conversas. As informações persistem quando registradas e versionadas.
