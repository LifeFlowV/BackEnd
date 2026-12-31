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

## D-009 — Custos em eventos que se repetem e compras no cartão (LF-004)
**Data:** 2026-12-22  
**Contexto:** a primeira versão não planejava séries nem ligava item a compra no cartão. Melhoria escolhida na rodada autônoma autorizada por Alisson.  
**Opções:** para séries, um orçamento único da série com exceções por data, ou um planejamento por data com botão para copiar; para cartão, tratar a compra como resolvida (some do "falta guardar") ou como conta a pagar.  
**Decisão:** cada data tem o próprio planejamento (itens e reserva), e os custos de outra data podem ser copiados. Cartão segue a regra de conta a pagar: o valor real da compra continua no "falta guardar" até a fatura ser quitada, e cada parcela quitada passa a contar como paga. Vale lançar a compra a partir do item ou vincular uma já lançada.  
Mudanças na série levam o planejamento junto: "somente esta" vai para o evento avulso; "esta e as próximas" vai para a série nova; datas em aberto que saem do calendário vão para a repetição mais próxima (até 6 dias). Sem repetição por perto, o planejamento fica marcado como fora da série e a reserva é liberada.  
Também mudou: com conta a pagar vinculada, o "falta guardar" usa o valor real dela, não a estimativa.  
**Consequências e riscos:** compra parcelada pede a reserva do total ainda não pago, mesmo que as faturas vençam depois do evento. Marcar o evento como realizado libera a reserva. Excluir uma repetição apaga o planejamento daquela data; despesas e compras continuam registradas. Migração V14 (só colunas novas).  
**Status:** implementada em branch, aguarda revisão de Alisson; sem merge/deploy.

## D-012 — Excluir um custo cancela a conta a pagar dele
**Data:** 2026-12-22  
**Contexto:** ao excluir um item com despesa ainda não paga, a conta a pagar continuava prevista em Transações.  
**Opções:** manter como estava; apagar o lançamento; cancelar o lançamento.  
**Decisão:** cancelar, para sair das previsões sem apagar o histórico. Despesa paga continua exigindo estorno antes. Compra no cartão não é alterada. Excluir o evento inteiro continua mantendo as despesas, como já avisa a tela.  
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
**Desfazer importação (V20; alterado em 2026-12-22 a pedido de Alisson):** segue a regra geral de que liquidado só sai por estorno. Cada lançamento da importação é estornado (contrapartida na data da liquidação original, para o saldo de cada dia ficar correto); a conta prevista que ela deu como paga volta como um novo lançamento previsto igual, e o item de custo de evento passa a apontar para ele; a data de conta recorrente é liberada. As linhas podem ser importadas de novo. O que foi alterado, estornado ou cancelado depois fica como está.  
**Consequências e riscos:** o reconhecimento de duplicados por valor e data é uma sugestão e pode errar, por isso a pessoa confere. Os formatos de CSV foram testados com exemplos escritos para isso, não com extratos reais. Extrato de cartão de crédito em OFX é recusado.  
**Status:** proposta no PR, aguarda revisão de Alisson.

## D-011 — Cópia dos dados e exclusão da conta
**Data:** 2026-12-22  
**Contexto:** pendência registrada em CONTA_SEGURANCA_2026-12-22.md (direitos previstos na LGPD).  
**Opções:** exclusão imediata, ou desativar e apagar depois de um prazo (exigiria tarefa agendada, que o servidor gratuito não garante).  
**Decisão:** cópia em um arquivo JSON e exclusão imediata, com senha e a palavra EXCLUIR; as tabelas são descobertas pela coluna `user_id`.  
**Consequências e riscos:** não há como recuperar uma conta excluída pelo app; cópias de segurança do provedor do banco seguem o prazo dele. Tabela nova com dados de uma pessoa precisa ter `user_id` (ou ser apagada em cascata).  
**Status:** proposta no PR, aguarda revisão.


## D-012 — Cópia diária do banco pelo GitHub Actions
**Data:** 2026-12-22  
**Contexto:** o plano gratuito do Supabase não faz cópia, e a hospedagem do servidor está sendo reavaliada.  
**Opções:** agendar no servidor (depende do Render, que dorme), no computador de uma pessoa (precisa estar ligado), plano pago do Supabase, ou GitHub Actions.  
**Decisão:** GitHub Actions no repositório privado, arquivo cifrado com senha que fica com o responsável, teste de restauração a cada execução e retenção de 30 dias. Ver `COPIA_DO_BANCO.md`.  
**Consequências e riscos:** o endereço do banco com senha passa a existir também nos segredos do GitHub; perder a senha da cópia inutiliza os arquivos; dados de conta excluída permanecem nas cópias por até 30 dias.  
**Status:** proposta no PR, aguarda revisão.

## D-013 — Metas de economia
**Data:** 2026-12-22  
**Contexto:** escolha de Alisson entre as funções grandes propostas.  
**Opções:** guardar como transferência para uma conta separada, ou reserva virtual como a dos eventos.  
**Decisão:** reserva virtual, com prazo opcional e quanto guardar por mês. O guardado sai do "livre até o fim do mês" e do "disponível".  
**Consequências e riscos:** quem de fato move o dinheiro para uma poupança cadastrada no app continua com ele no saldo consolidado, e a meta o marca como não livre. Migração V21 (só tabelas novas, com RLS). Meta com prazo aparece no Calendário nesse dia (pedido de Alisson); não vira lembrete nem vai para o Google Agenda, e meta sem prazo não aparece.  
**Status:** publicada.

## D-014 — Sincronização com o Google Agenda
**Data:** 2026-12-22  
**Contexto:** escolha de Alisson entre as funções grandes: ver os compromissos nos dois lados.  
**Opções:** agenda principal (`calendar.events`) ou uma agenda separada criada pelo app (`calendar.app.created`, que não mostra os compromissos que a pessoa já tem).  
**Decisão:** agenda principal, nos dois sentidos, sincronizando quando o app é usado (sem tarefa agendada nem notificações do Google). Migração V22 (só tabelas novas, com RLS).  
**Consequências e riscos:** apagar em um lado apaga no outro. O escopo é sensível para o Google: sem a verificação do app, a tela de autorização mostra um aviso e há limite de 100 pessoas; em modo de teste o acesso vence a cada 7 dias.  
**Status:** em PR, aguarda revisão de Alisson.

## D-015 — Login mantido por 7 dias
**Data:** 2026-12-22  
**Contexto:** o login vencia depois de 8 horas sem uso; Alisson aprovou 7 dias antes do teste com usuários.  
**Opções:** 7 dias contados do login, ou 7 dias sem uso (o prazo recomeça enquanto a pessoa usa o app).  
**Decisão:** 7 dias sem uso. Sessão e cookie (`Max-Age`) de 7 dias; o cookie é reenviado a cada pedido logado. Junto: pedido sem login não cria mais sessão, e sessão gravada que não pode ser lida (depois de uma atualização) só pede login de novo.  
**Consequências e riscos:** quem usa o app toda semana não precisa entrar de novo (não há prazo máximo). Num aparelho compartilhado ou perdido, o acesso continua por até 7 dias: sair, excluir a conta ou redefinir a senha encerra na hora, e trocar a senha encerra os outros aparelhos. Quem já estava logado passa ao novo prazo no próximo login.  
**Status:** publicada com o PR desta mudança.

## D-016 — Limites contra abuso e prazo máximo do login
**Data:** 2026-12-23  
**Contexto:** revisão de segurança antes de abrir o teste. Alisson aprovou as correções e escolheu o prazo máximo.  
**Opções:** prazo de 30 ou 90 dias, ou sem prazo (D-015). Para o bloqueio de login: confiar no endereço do X-Forwarded-For (forjável) ou combinar cliente, rede (CF-Connecting-IP) e aparelho conhecido.  
**Decisão:** login acaba 90 dias depois de entrar, mesmo com uso; botão "Sair de todos os aparelhos". Login: 5 erros por e-mail e cliente, 10 por e-mail e rede, 20 por conta, 30 por cliente e 200 por rede em 15 minutos; aparelho que já entrou (cookie `LIFEFLOW_DEVICE`, assinado com o hash da senha) conta à parte. Cadastro: 15 por hora e 30 por dia por cliente, 60 por hora por rede, 200 por dia no total. Recuperação de senha: por cliente 5/hora e 10/dia, por rede 20/hora e 30/dia, por conta 3/hora e 5/dia, 100/dia no total, com aviso ao remetente aos 80%. Envio de no máximo 64 KB (2 MB no extrato).  
**Consequências e riscos:** contadores em memória (zeram quando o servidor reinicia). Depende de o Render entregar o CF-Connecting-IP (conferir depois de publicar); sem ele o limite por rede vale o mesmo que o por cliente. Quem estiver em aparelho novo durante um ataque vindo de várias redes ainda espera 15 minutos ou usa "Esqueci a senha". Os limites são ajustáveis em `lifeflow.*`.  
**Status:** publicada em 23/12.  
**Conferido em 24/12:** pelo site, a Vercel escreve o endereço da pessoa no X-Forwarded-For. No acesso direto ao Render, o CF-Connecting-IP vem da Cloudflare e não dá para inventar (pedido com um falso recebe 403), mas o X-Forwarded-For dá, então ali só o limite por rede é confiável. O cabeçalho `Forwarded` passou a ser ignorado. `GET /api/actuator/health` responde `X-Rede-Informada: sim` quando o CF-Connecting-IP chega. Fechar o resto exigiria um segredo entre Vercel e Render (não feito).

## D-017 — Confirmação do e-mail no cadastro
**Data:** 2026-12-24  
**Contexto:** revisão de segurança de 23/12: dava para abrir conta com o e-mail de outra pessoa, e a tela de cadastro revelava se um e-mail já tinha conta.  
**Opções:** criar a conta na hora e marcar "não confirmado" (exige mexer nas contas existentes e decidir o que bloquear), ou só criar a conta depois da confirmação. No link: entrar direto, ou pedir a senha escolhida no cadastro.  
**Decisão:** o pedido de cadastro fica em `pending_signup` (V24) e a conta nasce quando a pessoa abre o link e digita a senha do cadastro (sem a senha, quem recebesse um cadastro feito por outra pessoa poderia ativar uma conta com a senha dela). A resposta é a mesma para e-mail novo ou já cadastrado; quem já tem conta recebe um aviso com os caminhos para entrar. Link de 24 horas e uso único; 3 mensagens por hora e 5 por dia por endereço, 150 por dia no total (a recuperação de senha mantém os 100 dela). Vale só com envio de e-mail e `APP_BASE_URL` configurados; `SIGNUP_CONFIRM_EMAIL=false` volta ao cadastro direto. Contas existentes não mudam.  
**Consequências e riscos:** se o envio de e-mail falhar (chave do Brevo vencida, por exemplo), ninguém novo consegue se cadastrar até corrigir ou desligar a confirmação. Publicar o site antes do servidor: o site novo funciona com o servidor antigo, o contrário não.  
**Status:** em PR.

## D-018 — Spring Boot 4.1
**Data:** 2026-12-24  
**Contexto:** o Spring Boot 3.5 não recebe correções gratuitas desde junho de 2026, e o 4.0 deixa de receber em 31/12/2026.  
**Opções:** 4.1 (correções gratuitas até julho de 2027, quatro versões de correção) ou 4.2 (até dezembro de 2027, lançado em novembro de 2026 e com mudança na leitura dos cabeçalhos do proxy).  
**Decisão:** 4.1.4. Passar para o 4.2 é uma troca pequena, a fazer antes de julho de 2027; nele, `server.forward-headers-strategy` dá lugar a `server.request.header.forwarded`.  
**Consequências e riscos:** Jackson 3 configurado para escrever e ler o mesmo JSON de antes (`use-jackson2-defaults`). Os erros da API deixam de trazer `"type": "about:blank"`, e o título do erro 422 passa a ser "Unprocessable Content"; o site não usa nenhum dos dois. O cookie de sessão passou a ser declarado no código (`SessionCookieConfig`). Testado aqui: quem já estava logado continua logado depois da troca; numa volta à versão anterior, quem entrou na nova precisa entrar de novo.  
**Status:** em PR, aguarda o ok de Alisson para publicar.

## D-019 — Desfazer pagamento marcado por engano
**Data:** 2026-12-30  
**Contexto:** varredura de 24/12: parcela de dívida, fatura e conta recorrente marcadas como pagas não podiam ser desfeitas; pagar a fatura antes de fechar recusava novas compras; adiantar a data do saldo inicial tirava pagamentos do saldo sem aviso.  
**Decisão:** o estorno passa a valer também para pagamentos gerados: cria a contrapartida no dia do pagamento e reabre a obrigação (o registro do pagamento de dívida ou fatura é apagado; a data da conta recorrente é liberada). Fatura paga até o dia do fechamento aceita novas compras e volta a ter saldo. A data do saldo inicial não pode passar por cima de um lançamento pago. Excluir obrigação recorrente apaga a obrigação mesmo com histórico; os lançamentos ficam. Sem migração de banco.  
**Consequências e riscos:** multa e desconto só saem da parcela quando não sobra nenhum pagamento nela. O site novo precisa do servidor novo para o botão "Desfazer pagamento" (o servidor antigo recusa com 422).  
**Status:** em PR.
