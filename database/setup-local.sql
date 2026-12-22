-- Banco local de desenvolvimento e de testes. Rode uma vez, como administrador do PostgreSQL:
--   psql -U postgres -f database/setup-local.sql
-- A senha abaixo vale só para o seu computador; nunca use em um banco publicado.
CREATE ROLE lifeflow LOGIN PASSWORD 'lifeflow_dev';
CREATE DATABASE lifeflow OWNER lifeflow;
CREATE DATABASE lifeflow_test OWNER lifeflow;
