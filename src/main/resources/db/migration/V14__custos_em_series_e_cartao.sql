-- LF-004: custos em eventos que se repetem e compras no cartão. Só acrescenta colunas; linhas antigas continuam válidas.

-- Em eventos que se repetem, cada data tem o próprio planejamento. Nulo = evento sem repetição.
ALTER TABLE event_cost_item     ADD COLUMN occurrence_date DATE;
ALTER TABLE event_reserve_entry ADD COLUMN occurrence_date DATE;

-- Compra no cartão que cobriu o item. Excluir a compra apenas desfaz o vínculo.
ALTER TABLE event_cost_item ADD COLUMN card_purchase_id UUID REFERENCES card_purchase (id) ON DELETE SET NULL;
CREATE UNIQUE INDEX ux_event_cost_item_card_purchase ON event_cost_item (card_purchase_id) WHERE card_purchase_id IS NOT NULL;
