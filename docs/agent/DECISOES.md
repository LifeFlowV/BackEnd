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

## D-007 — Custo estimado e reserva por evento (LF-004/LF-005)
**Data:** 2026-12-22  
**Contexto:** Alisson autorizou desenhar e implementar sem revisão prévia do desenho, com as decisões registradas no pull request.  
**Opções:** reserva como transferência para uma conta separada (exigiria conta e lançamentos a cada reserva) ou reserva virtual; gasto real informado à mão no item ou vindo de uma transação.  
**Decisão:** reserva virtual, que só reduz o "disponível"; realizado vem de uma despesa criada a partir do item e vinculada a ele; alternativas por grupo, contando apenas a escolhida; planejamento só em eventos sem repetição; evento encerrado libera a reserva.  
**Consequências e riscos:** compras no cartão não podem ser vinculadas a um item nesta versão; a reserva não impede gastar o dinheiro em outra coisa (o app só mostra o disponível).  
**Status:** implementada em branch, aguarda revisão de Alisson; sem merge/deploy.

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

## D-006 — Proposta de correção das regressões de cartão (LF-003)
**Data:** 2026-10-30  
**Contexto:** reprodução local confirmou conflito entre parcelas zeradas planejadas e CHECK amount > 0, além de vencimento coincidente com fechamento em meses curtos.  
**Opções:** permitir zeros exigiria mudança de esquema e regras de fatura; reduzir silenciosamente o número de parcelas mudaria o pedido do usuário.  
**Decisão proposta no PR:** manter a regra já exigida pelo banco, rejeitando combinações inválidas com erro no campo installments; calcular vencimento usando datas efetivas e enviá-lo ao mês seguinte quando não for posterior ao fechamento. Preservar MoneyRules compartilhado e datas já persistidas.  
**Consequências:** caso inválido passa de HTTP 409 genérico para 422 orientado ao formulário. Correção de cálculo só se aplica a faturas novas; sem saneamento histórico automático.  
**Evidência:** [LF003_2026-10-30.md](LF003_2026-10-30.md), 154 testes aprovados após reproduzir sete falhas nos 12 casos novos.  
**Status:** proposta implementada e testada em branch; aguarda revisão, sem merge/deploy.

## D-008 — Lembretes calculados, sem serviço de envio
**Data:** 2026-12-22  
**Contexto:** pedido de avisar sobre compromissos, tarefas e contas a vencer, com o usuário ausente e autonomia para decidir o desenho.  
**Opções:** tarefa agendada gravando notificações (o servidor gratuito hiberna e perderia horários); e-mail ou push (exige serviço externo, chaves e possivelmente custo); cálculo na hora sobre o calendário.  
**Decisão:** calcular na hora; gravar só preferências e dispensas; avisar dentro do app e, se o usuário permitir, pelo navegador enquanto o app estiver aberto. A API devolve `remindOn` para o app de celular agendar notificações locais depois.  
**Consequências e riscos:** não há aviso com o app fechado até a entrega do celular. A migração é a V13 e depende da ordem V11, V12, V13 (o Flyway recusa versão menor aplicada depois).  
**Status:** proposta no PR, aguarda revisão.

## D-010 — Importação de extrato por arquivo (OFX/CSV)
**Data:** 2026-12-22  
**Contexto:** melhoria escolhida na rodada autônoma que Alisson liberou, para lançar receitas e despesas sem digitar. D-003 e LF-009 deixam integrações bancárias fora do escopo; aqui não há conexão com banco, só um arquivo que a própria pessoa baixa e envia.  
**Opções:** ler o arquivo no servidor (envio do arquivo inteiro e outro leitor para o modo demonstração) ou no aparelho; lançar tudo direto ou passar por conferência.  
**Decisão:** o arquivo é lido no aparelho e só as linhas vão ao servidor; conferência antes de gravar; lançamentos importados entram liquidados na data do extrato e pelas regras normais; conta prevista ou recorrente de mesmo valor é dada como paga; pagamento de fatura ou parcela fica desmarcado; importação é tudo ou nada; `import_ref` (V15) impede lançar a mesma linha duas vezes na mesma conta.  
**Desfazer importação (V20):** exceção à regra de que liquidado só sai por estorno, porque é a correção de um arquivo ou conta errados. Apaga só o que aquela importação criou, devolve a prevista o que ela deu como pago e mantém o que foi alterado, estornado ou cancelado depois. Está em commit separado: se Alisson preferir manter a regra, basta retirá-lo.  
**Consequências e riscos:** o reconhecimento de duplicados por valor e data é uma sugestão e pode errar, por isso a pessoa confere. Os formatos de CSV foram testados com exemplos escritos para isso, não com extratos reais. Extrato de cartão de crédito em OFX é recusado.  
**Status:** proposta no PR, aguarda revisão de Alisson.
