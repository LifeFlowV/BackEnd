# LifeFlow Backend

API REST do LifeFlow, desenvolvida com Java 21, Spring Boot, Spring Data JPA, Flyway e PostgreSQL.

## Execução local

Requisitos: Java 21, Maven 3.9+ e PostgreSQL 15+.

1. Crie um banco PostgreSQL para o LifeFlow.
2. Configure `DB_URL`, `DB_USER`, `DB_PASSWORD` e opcionalmente `APP_ZONE` no ambiente.
3. Execute:

```bash
mvn spring-boot:run
```

O serviço inicia em `http://localhost:8080`. As migrações Flyway são aplicadas na inicialização e as rotas da API começam em `/api`.

## Orçamentos mensais

`GET /api/budgets?month=AAAA-MM` lista os limites do mês autenticado. `PUT /api/budgets` cria ou atualiza o limite para uma categoria de despesas, recebendo `categoryId`, `month` e `limitAmount`. `DELETE /api/budgets/{id}` remove um limite. O cálculo considera despesas liquidadas pela data de liquidação e parcelas de cartão pelo vencimento da fatura; orçamentos em categorias principais também somam suas subcategorias.

## Custo estimado de eventos

`GET /api/event-plans` devolve o saldo consolidado, o total guardado para eventos, o disponível e o resumo de cada evento planejado. O planejamento de um evento fica em `GET /api/events/{id}/plan`, com itens em `/plan/items` (criar, editar, excluir, `/{itemId}/select` para escolher uma alternativa e `/{itemId}/expense` para registrar a despesa) e reservas em `/plan/reserves`.

- Itens com o mesmo `optionGroup` são alternativas; só o escolhido entra na estimativa.
- A reserva é virtual: não cria lançamento nem muda saldo de conta. Valor positivo guarda, negativo libera.
- Guardado = reserva menos o que já foi pago. Falta guardar = itens ainda não pagos menos o guardado.
- Evento realizado, não realizado ou cancelado libera a reserva. Excluir o evento remove o planejamento, mas não as despesas já lançadas.
- Em eventos que se repetem, cada data tem o próprio planejamento: todas as rotas de `/plan` recebem `?occurrence=AAAA-MM-DD`. `POST /plan/copy` repete os custos de outra data. Mudar a série leva junto o planejamento das datas em aberto.
- `POST /plan/items/{itemId}/card-purchase` lança a compra no cartão (`cardId`, `amount`, `installments`, `date`) ou vincula uma já lançada (`purchaseId`); `DELETE` desfaz só o vínculo. A compra conta como a pagar até a fatura ser quitada.

## Lembretes

Calculados na hora a partir da agenda e das contas; nada é copiado nem agendado no servidor. Somente preferências e dispensas são gravadas (`V13__lembretes.sql`).

- `GET /api/reminders?ahead=N` (0 a 30): itens pendentes que já pedem aviso. Com `ahead`, inclui os que passam a valer nos próximos N dias, com o dia do aviso em `remindOn` (para agendar notificações no aparelho).
- `GET/PUT /api/reminders/settings`: antecedência por grupo (padrão: compromissos 1 dia, tarefas no dia, contas 3 dias).
- `POST /api/reminders/dismissals` com `{"keys":[...]}` dispensa; `DELETE` no mesmo caminho restaura tudo. Remarcar o item cria uma chave nova e o lembrete volta.
- Contas atrasadas aparecem por até 180 dias e tarefas por 90; tarefa repetida atrasada gera um único aviso. Compromisso que já passou não aparece.

## Regras de parcelas e faturas

Compras no cartão exigem ao menos R$ 0,01 por parcela. Uma combinação de valor e quantidade que gere parcela zerada é recusada com HTTP 422 no campo `installments`, antes de salvar a compra. O rateio distribui centavos extras desde a primeira parcela.

Fechamento e vencimento em dias inexistentes usam o último dia do mês. Se o vencimento ajustado não for posterior ao fechamento ajustado, vence no mês seguinte. Faturas já existentes mantêm suas datas; a regra de cálculo não reescreve registros históricos.

## Conta e recuperação de senha

`POST /api/auth/password/forgot` (`email`) responde 202 exista ou não a conta e envia um link de uso único, válido por 30 minutos. `POST /api/auth/password/reset` (`token`, `newPassword`) troca a senha e encerra as sessões abertas. Trocar a senha em `/api/auth/password` encerra as outras sessões.

O envio por e-mail vem desativado (a API responde 503). Para ativar no Render, crie uma conta gratuita no [Brevo](https://www.brevo.com/), valide um remetente, gere uma chave de API e defina:

| Variável | Valor |
|---|---|
| `MAIL_PROVIDER` | `brevo` |
| `BREVO_API_KEY` | a chave de API (secreta) |
| `MAIL_FROM` | o e-mail remetente validado no Brevo |
| `APP_BASE_URL` | o endereço do site, por exemplo `https://seu-site.vercel.app` |

Em desenvolvimento, `MAIL_PROVIDER=log APP_BASE_URL=http://localhost:5173` escreve o link no log em vez de enviar. Esse modo é recusado no perfil `prod`.

## Testes e build

Os testes de integração usam PostgreSQL local do perfil `test`, configurado em `src/test/resources/application-test.yml`. Execute `mvn test` com o banco de teste disponível. O pacote pode ser criado com `mvn -DskipTests package`.

## Render

O `Dockerfile` e `render.yaml` configuram o serviço. No Render, defina `POSTGRES_PRISMA_URL` com a URL do PostgreSQL Supabase, além de `SPRING_PROFILES_ACTIVE=prod` e `APP_ZONE=America/Sao_Paulo`. Mantenha credenciais somente nas variáveis secretas do Render.
