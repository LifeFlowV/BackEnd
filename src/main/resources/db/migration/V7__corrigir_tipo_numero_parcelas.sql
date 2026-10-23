-- Alinha os números das parcelas com as entidades Java, que usam int/INTEGER.
-- ALTER TYPE preserva os dados das migrações anteriores.
ALTER TABLE card_installment
    ALTER COLUMN number TYPE INTEGER;

ALTER TABLE debt_installment
    ALTER COLUMN number TYPE INTEGER;
