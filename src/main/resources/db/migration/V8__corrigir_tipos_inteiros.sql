-- Alinha as colunas mapeadas como int nas entidades Java com PostgreSQL INTEGER.
ALTER TABLE credit_card
    ALTER COLUMN closing_day TYPE INTEGER,
    ALTER COLUMN due_day TYPE INTEGER;

ALTER TABLE card_purchase
    ALTER COLUMN installments_count TYPE INTEGER;

ALTER TABLE debt
    ALTER COLUMN installments_count TYPE INTEGER;
