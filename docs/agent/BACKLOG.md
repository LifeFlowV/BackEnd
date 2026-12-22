# Backlog priorizado
Atualizado em 2026-10-30. Prioridades propostas, sujeitas à revisão conforme código atual e discussão do usuário.

| ID | Prioridade | Entrega | Critério de aceite | Estado |
|---|---|---|---|---|
| LF-001 | P0 | Confirmar integração real frontend da organização ↔ Vercel | Configuração Git da Vercel identifica owner/repo e branch; registrar evidência sem segredos | Concluída: conexão atual e main da publicação verificadas; ver baseline |
| LF-002 | P0 | Estabelecer linha de base do sistema atual | Executar ou justificar impedimentos de testes backend/frontend, migrações e smoke test controlado, sem tocar dados de produção | Concluída: baseline local; smoke via MockMvc; E2E navegador/HTTP pendente |
| LF-003 | P0 | Revalidar casos financeiros históricos | Reproduzir ou descartar no código atual casos de parcelas zeradas e ciclo de fatura; criar issues somente se confirmados | Reproduzida; duas correções e 12 casos novos em revisão, ver LF003_2026-10-30.md |
| LF-004 | P1 | Definir proposta de planejamento de evento futuro | Desenhar jornada hackathon, estimativa alimentação/hospedagem/transporte, alternativas e reserva; revisar com usuário antes de codificar | Desenho em D-007; implementado junto com a LF-005, aguarda revisão |
| LF-005 | P1 | Implementar primeiro incremento aprovado de planejamento de eventos | Critérios de aceite e testes definidos após LF-004; sem romper calendário/finanças existentes | Primeira versão em PR (2026-12-22), sem merge/deploy |
| LF-006 | P1 | Melhorar documentação e execução local | Instruções testadas para Java/Maven/PostgreSQL, frontend e variáveis de ambiente sem segredos | Pendente |
| LF-007 | P2 | Revisar segurança, consistência e concorrência | Matriz de testes de autorização, sessão, duplicidade de pagamento e transações, com resultados explícitos | Proposta |
| LF-008 | Futuro | Carteiras de investimentos | Somente pesquisa/requisitos após decisão específica | Fora do escopo atual |
| LF-009 | Futuro | Integrações bancárias | Somente pesquisa/requisitos após decisão específica, observando privacidade e consentimento | Fora do escopo atual |
| LF-010 | P1 | Alinhar explicação das parcelas no frontend | Texto e prévia coerentes com distribuição de centavos desde a primeira parcela; verificar no navegador com dados locais | Pendente: texto atual indica última parcela, divergência estática confirmada |

## Regras do backlog
- Não transformar auditoria antiga em confirmação de bug.
- Abrir entregas pequenas com critérios verificáveis; vincular PRs e testes.
- Registrar decisões de escopo em `DECISOES.md` e refletir avanço em `RETOMADA.md`.

## Resultado da baseline de 2026-10-30
Evidências e limites em [BASELINE_2026-10-30.md](BASELINE_2026-10-30.md). LF-001 e LF-002 atendidas no escopo acima. Próxima prioridade: LF-003, começando pela divergência entre o nome e as expectativas de parcelas zeradas em InstallmentPlannerTest e pelos limites de ciclo de fatura; nenhum defeito novo declarado.

Pendência de validação transversal: executar fluxo frontend → backend → banco com navegador e dados descartáveis, sem usar produção. LF-006 permanece aberta para tornar a preparação local reproduzível (snapshot privado por conector e caminhos de ferramentas foram contornos específicos desta máquina).

## Resultado da LF-003 — 2026-10-30
Reprodução concluída e correções propostas na branch `fix/lifeflow-parcelas-ciclo-lf003`; revisão pendente. Ver [LF003_2026-10-30.md](LF003_2026-10-30.md): sete falhas reproduzidas antes das correções; 154 testes aprovados depois. Nenhuma migração ou alteração de fatura histórica. Próximas ações: revisar o PR, LF-010 e E2E em ambiente descartável; depois especificar LF-004 com o usuário.
