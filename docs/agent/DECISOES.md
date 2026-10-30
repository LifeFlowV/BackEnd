# Registro de decisões
Atualizado em 2026-10-30. Novas decisões: adicionar data, contexto, alternativas, decisão, consequência e responsável quando conhecido.

## D-001 — Contexto persistente no Git
**Data:** 2026-10-30  
**Decisão:** manter instruções e registros de acompanhamento versionados neste backend da organização, com branch/PR de revisão.  
**Motivo:** permitir discutir ideias por voz/chat e retomá-las sem depender da retenção de todas as conversas.  
**Limite:** agente lê e atualiza arquivos **quando executa uma tarefa**; não há memória automática perfeita nem trabalho contínuo.

## D-002 — Foco de produto
**Data:** 2026-10-30  
**Decisão:** direcionar LifeFlow à combinação de finanças, calendário e preparação de despesas futuras.  
**Exemplo:** planejamento de hackathon em duas semanas com alimentação, hospedagem e alternativas de transporte.  
**Consequência:** avaliar fluxo de evento e reserva financeira como possível próximo incremento, após levantamento do estado atual.

## D-003 — Escopo postergado
**Data:** 2026-10-30  
**Decisão:** tratar carteiras de investimento e integrações bancárias como ideias futuras, não como itens autorizados para implementação.

## D-004 — Fontes canônicas
**Data:** 2026-10-30  
**Decisão:** usar `LifeFlowV/BackEnd` e `LifeFlowV/FrontEnd` como repositórios da organização; usar cópias pessoais apenas como histórico.  
**Verificado em 2026-10-30:** conexão Git atual LifeFlowV/FrontEnd e publicação production READY originada de main/dcdb7df, por get_git_deployment_context e get_deployment. Ver [baseline](BASELINE_2026-10-30.md).

## Modelo para próximas decisões
### D-XXX — Título
- Data:
- Contexto:
- Opções discutidas:
- Decisão:
- Consequências e riscos:
- Evidência/links:
- Status: proposta | aceita | substituída

## D-005 — Limites da linha de base
**Data:** 2026-10-30  
**Contexto:** retomada autorizada de LF-001/LF-002 sem produção.  
**Decisão operacional:** executar suítes existentes em snapshot/clone fixados, com PostgreSQL local isolado, e registrar separadamente testes automatizados, migrações e verificações ainda pendentes. Não mudar código ou regras financeiras nesta entrega.  
**Consequência:** 142 testes backend e 25 frontend aprovados não equivalem a E2E publicado nem a validação de todas as regras de produto. LF-003 é a próxima entrega recomendada; divergências devem ser reproduzidas antes de issues/correções.  
**Evidência:** [BASELINE_2026-10-30.md](BASELINE_2026-10-30.md).  
**Status:** aplicada nesta avaliação.
