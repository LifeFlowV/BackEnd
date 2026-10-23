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

## Testes e build

Os testes de integração usam PostgreSQL local do perfil `test`, configurado em `src/test/resources/application-test.yml`. Execute `mvn test` com o banco de teste disponível. O pacote pode ser criado com `mvn -DskipTests package`.

## Render

O `Dockerfile` e `render.yaml` configuram o serviço. No Render, defina `POSTGRES_PRISMA_URL` com a URL do PostgreSQL Supabase, além de `SPRING_PROFILES_ACTIVE=prod` e `APP_ZONE=America/Sao_Paulo`. Mantenha credenciais somente nas variáveis secretas do Render. Configure também a URL da API e os domínios permitidos conforme o deploy do frontend e as regras de autenticação/cookies.
