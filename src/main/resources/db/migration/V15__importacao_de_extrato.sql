-- Importação de extrato (arquivo enviado pela pessoa). Só acrescenta uma coluna: nenhum dado existente muda.
-- A V14 está reservada para a ampliação dos custos de eventos (out-of-order permite qualquer ordem de publicação).

-- Identificação da linha do extrato que originou (ou confirmou) a transação, para não lançar a mesma linha duas vezes.
ALTER TABLE financial_transaction ADD COLUMN import_ref VARCHAR(120);

CREATE UNIQUE INDEX uq_fintx_import_ref ON financial_transaction (user_id, account_id, import_ref) WHERE import_ref IS NOT NULL;
