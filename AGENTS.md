# Instruções para assistentes de desenvolvimento do LifeFlow

Estas instruções se aplicam a todo o repositório, salvo instruções mais específicas em AGENTS.md de subdiretórios. Preserve instruções existentes e verifique se novas instruções surgiram antes de editar.

## Missão
Ajudar a desenvolver o LifeFlow com continuidade **documentada**, sem introduzir agente, chatbot ou serviço de monitoramento dentro da aplicação. Conversas por voz ou chat são entradas de discussão: decisões só se tornam contexto persistente após registro nos arquivos versionados.

## Leitura obrigatória ao iniciar uma tarefa
1. Leia `README.md` e as instruções AGENTS.md aplicáveis.
2. Leia `docs/agent/RETOMADA.md`, `VISAO_PRODUTO.md`, `ESTADO_ATUAL.md`, `DECISOES.md` e `BACKLOG.md`.
3. Confirme o escopo com os requisitos e confira o código atual antes de afirmar a existência de funcionalidades ou bugs.
4. Verifique a branch e o estado do Git; não confunda repositórios pessoais históricos com os repositórios da organização.

## Modo de trabalho
- Planeje a menor entrega útil; descreva objetivo, critérios de aceite, riscos e testes.
- Preserve dados financeiros, integridade transacional, autorização por usuário, autenticação e compatibilidade de API.
- Não altere produção, dados reais, segredos, variáveis de deploy, branch main ou serviços externos sem autorização específica.
- Não afirme que testes passaram sem executá-los. Diferencie verificação de código, teste automatizado, integração e teste de produção.
- Documente decisões novas em `DECISOES.md`, evidências/pendências em `ESTADO_ATUAL.md`, prioridades em `BACKLOG.md` e a próxima ação em `RETOMADA.md`.
- Ao concluir, informe arquivos alterados, comandos/testes realmente executados, riscos, pendências e link do PR, se existir.
- Prefira branch e pull request revisável; nunca faça merge ou deploy por conta própria.

## Escopo do produto
Finanças pessoais conectadas ao calendário e ao planejamento antecipado de gastos de eventos futuros. Investimentos e integrações bancárias são ideias futuras, não autorização para implementá-las. Consulte `docs/agent/VISAO_PRODUTO.md`.

## Repositórios e ambientes
Backend da organização: `LifeFlowV/BackEnd` (este repositório), Java 21/Spring Boot/Maven/PostgreSQL/Flyway.
Frontend da organização: `LifeFlowV/FrontEnd` (React/TypeScript/Vite). Confirmar vínculo exato da publicação Vercel antes de tratá-lo como comprovado.
Documentos de auditorias anteriores e cópias pessoais são referências históricas, nunca prova de defeito atual.
