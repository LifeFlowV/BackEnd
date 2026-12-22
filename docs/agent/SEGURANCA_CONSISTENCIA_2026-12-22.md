# Segurança, consistência e concorrência (LF-007) — 2026-12-22

Matriz automatizada sobre a branch reunida (`claude/versao-de-teste`), em PostgreSQL 16 local. Nada em produção.

## Autorização e sessão — `AccessMatrixIntegrationTest`
As rotas são lidas do próprio Spring, então uma rota nova entra na matriz sozinha (e o teste falha se ela tiver um id
no caminho que a matriz não conhece).

| Caso | Resultado |
|---|---|
| Toda rota privada sem sessão responde 401 | Aprovado |
| Toda rota que altera dados, sem token CSRF, responde 403 | Aprovado |
| Toda rota com id de outra pessoa responde 404 | Aprovado |
| Criar registros próprios apontando para conta, categoria, etiqueta, forma de pagamento, cartão ou tarefa alheia responde 404 | Aprovado |
| Listas, painel, relatórios, calendário e lembretes não trazem nada de outra pessoa | Aprovado |
| Dispensar um lembrete com a chave alheia não o esconde da dona | Aprovado |

## Duplicidade e concorrência — `ConcurrencyIntegrationTest`
Seis pedidos iguais ao mesmo tempo. Só um pode valer e nenhum pode responder erro 500.

| Caso | Antes | Depois |
|---|---|---|
| Pagar a mesma fatura | Aprovado | Aprovado |
| Pagar a mesma parcela de dívida | Aprovado | Aprovado |
| Liquidar e estornar a mesma transação | Aprovado | Aprovado |
| Registrar a mesma ocorrência de conta fixa | Aprovado | Aprovado |
| Compras simultâneas na mesma fatura ainda não criada | **Falhou**: parte das compras era recusada | Aprovado |
| Compra lançada durante o pagamento da fatura | **Falhou**: a parcela podia cair numa fatura quitada e nunca ser cobrada | Aprovado |
| Estornar uma transferência pelas duas pontas | **Falhou**: erro 500 (deadlock) | Aprovado |

Correções: compra, exclusão de compra e pagamento bloqueiam o cartão antes de mexer nas faturas; o estorno de
transferência bloqueia as duas pontas sempre na mesma ordem; uma disputa de registros que o banco cancele responde
409 ("tente novamente") em vez de 500.

## Limites desta verificação
- Testes pelo MockMvc com banco real; não é o ambiente publicado.
- A corrida de compra com pagamento depende de sincronismo: o teste repete 8 vezes, mas não prova todos os
  entrelaçamentos.
- Continua pendente: cadastro sem limite de tentativas e sem confirmação de e-mail (um limite por origem pode bloquear
  pessoas que chegam pelo mesmo proxy; decidir com o serviço de e-mail configurado).
