# Guia de retomada do LifeFlow
Atualizado em 2026-10-30.

## Como iniciar uma nova sessão (inclusive após conversa por voz)
1. Abra `LifeFlowV/BackEnd` e leia `AGENTS.md`, `README.md` e todos os documentos de `docs/agent/`.
2. Verifique branches, PRs e commits recentes no backend e no frontend organizacional `LifeFlowV/FrontEnd`.
3. Reavalie a última evidência em `ESTADO_ATUAL.md`; confirme antes de tratar status de serviços ou bugs como atuais.
4. Resuma objetivo, mudanças recentes, riscos e a menor próxima entrega para o usuário.
5. Ao executar trabalho, atualize backlog, decisões e estado com fatos e testes, além desta página.

## Última entrega: LF-006, LF-007 e dados da pessoa, 2026-12-22
Branch `claude/project-thread-20axkd` (BackEnd e FrontEnd), sobre `claude/versao-de-teste`. Matriz de segurança e
concorrência, três corridas corrigidas, baixar os dados e excluir a conta, guia de execução local. Sem migração nova.
Próximo passo: revisão do Alisson e publicação das entregas (ver "Próximos itens" no BACKLOG).

## Entrega anterior: custo estimado de eventos (LF-004/LF-005), 2026-12-22
Branch `claude/project-thread-5zoi1x` no BackEnd e no FrontEnd. Migração `V11__planejamento_de_eventos.sql` (só tabelas novas). Regras no README e em D-007. 167 testes aprovados em PostgreSQL 16 local; nenhuma ação em produção. Publicar: mesclar primeiro o BackEnd (o Render aplica a migração) e depois o FrontEnd.
Próximo passo possível: vincular compras no cartão a um item de custo; planejamento para eventos recorrentes.

## Entrega anterior: LF-003 (PR já mesclado)
Base backend `51f4b29` (PR #2 integrado externamente), frontend `dcdb7df`. Branch `fix/lifeflow-parcelas-ciclo-lf003`, 2026-10-30.
- Dois defeitos reproduzidos: combinações que geram parcela zero chegavam ao CHECK do banco/409 genérico; vencimentos em dias inexistentes podiam coincidir com fechamento.
- Correções propostas: validar antes de salvar, com erro 422 em installments; comparar datas efetivas e mover vencimento ao mês seguinte se necessário. Faturas históricas não foram alteradas.
- 12 casos novos: sete falharam antes. Após correções, 29 testes focados e 154 testes completos/19 suítes aprovados, sem falhas/erros/ignorados, em banco local isolado. Instância encerrada.
- Evidências, comandos e limites: [LF003_2026-10-30.md](LF003_2026-10-30.md). Baseline anterior: [BASELINE_2026-10-30.md](BASELINE_2026-10-30.md).
- Nenhum merge/deploy ou acesso a dados reais nesta execução. Não confundir teste MockMvc/PostgreSQL com E2E publicado.

## Próxima ação recomendada
1. Revisar o PR da LF-003 e revalidar commits antes de continuar.
2. LF-010: alinhar a explicação/prévia de parcelas no frontend; CardForms.tsx diz que o resto vai para a última, mas o backend distribui desde a primeira. Achado por inspeção de código, ainda sem teste de navegador.
3. Verificar fluxo frontend → API → banco por navegador em ambiente local descartável, incluindo erro de parcelas e ciclo de meses curtos. Não apontar esse fluxo para produção.
4. Avaliar datas históricas somente em tarefa separada, com autorização antes de acessar ou modificar produção.
5. Depois discutir e especificar LF-004 (planejamento antecipado do hackathon), antes de implementar.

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
