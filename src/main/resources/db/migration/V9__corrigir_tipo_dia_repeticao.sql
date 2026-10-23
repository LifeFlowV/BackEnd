-- O campo month_day é Integer na entidade RecurrenceRule.
ALTER TABLE recurrence_rule
    ALTER COLUMN month_day TYPE INTEGER;
