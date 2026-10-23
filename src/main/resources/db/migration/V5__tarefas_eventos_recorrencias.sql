-- Fase 5/6: recorrências, tarefas (com subtarefas), eventos e obrigações financeiras recorrentes.

CREATE TABLE recurrence_rule (
    id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID        NOT NULL REFERENCES app_user (id),
    frequency   VARCHAR(10) NOT NULL CHECK (frequency IN ('DAILY','WEEKLY','MONTHLY','YEARLY')),
    interval_n  INTEGER     NOT NULL DEFAULT 1 CHECK (interval_n BETWEEN 1 AND 365),
    weekdays    VARCHAR(40),
    month_mode  VARCHAR(20) NOT NULL DEFAULT 'DAY_OF_MONTH' CHECK (month_mode IN ('DAY_OF_MONTH','LAST_DAY','LAST_BUSINESS_DAY')),
    month_day   SMALLINT    CHECK (month_day BETWEEN 1 AND 31),
    start_date  DATE        NOT NULL,
    until_date  DATE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    version     BIGINT      NOT NULL DEFAULT 0
);

-- Ocorrência removida ("apenas esta"): não é gerada, mas o histórico das outras permanece.
CREATE TABLE recurrence_exception (
    id              UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID        NOT NULL REFERENCES app_user (id),
    rule_id         UUID        NOT NULL REFERENCES recurrence_rule (id) ON DELETE CASCADE,
    occurrence_date DATE        NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    version         BIGINT      NOT NULL DEFAULT 0,
    UNIQUE (rule_id, occurrence_date)
);

CREATE TABLE task (
    id                 UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id            UUID        NOT NULL REFERENCES app_user (id),
    parent_task_id     UUID        REFERENCES task (id) ON DELETE CASCADE,
    title              VARCHAR(160) NOT NULL,
    description        VARCHAR(1000),
    task_date          DATE,
    start_time         TIME,
    end_time           TIME,
    priority           VARCHAR(10) NOT NULL DEFAULT 'NORMAL' CHECK (priority IN ('LOW','NORMAL','HIGH','URGENT')),
    status             VARCHAR(12) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','IN_PROGRESS','DONE','CANCELED')),
    category_id        UUID        REFERENCES category (id),
    notes              VARCHAR(500),
    completed_at       TIMESTAMPTZ,
    recurrence_rule_id UUID        REFERENCES recurrence_rule (id),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    version            BIGINT      NOT NULL DEFAULT 0,
    CHECK (end_time IS NULL OR start_time IS NULL OR end_time > start_time)
);
CREATE INDEX ix_task_user_date ON task (user_id, task_date);
CREATE INDEX ix_task_parent ON task (parent_task_id);

CREATE TABLE task_tag (
    task_id UUID NOT NULL REFERENCES task (id) ON DELETE CASCADE,
    tag_id  UUID NOT NULL REFERENCES tag (id) ON DELETE CASCADE,
    PRIMARY KEY (task_id, tag_id)
);

CREATE TABLE event (
    id                 UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id            UUID         NOT NULL REFERENCES app_user (id),
    title              VARCHAR(160) NOT NULL,
    description        VARCHAR(1000),
    event_date         DATE         NOT NULL,
    start_time         TIME,
    end_time           TIME,
    all_day            BOOLEAN      NOT NULL DEFAULT FALSE,
    location           VARCHAR(160),
    category_id        UUID         REFERENCES category (id),
    status             VARCHAR(12)  NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED','DONE','NOT_DONE','CANCELED')),
    notes              VARCHAR(500),
    recurrence_rule_id UUID         REFERENCES recurrence_rule (id),
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version            BIGINT       NOT NULL DEFAULT 0,
    CHECK (all_day OR (start_time IS NOT NULL AND end_time IS NOT NULL AND end_time > start_time))
);
CREATE INDEX ix_event_user_date ON event (user_id, event_date);

CREATE TABLE event_tag (
    event_id UUID NOT NULL REFERENCES event (id) ON DELETE CASCADE,
    tag_id   UUID NOT NULL REFERENCES tag (id) ON DELETE CASCADE,
    PRIMARY KEY (event_id, tag_id)
);

-- Estado por ocorrência de itens recorrentes (conclusão de tarefa, realizado/não realizado de evento).
CREATE TABLE occurrence_state (
    id              UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID        NOT NULL REFERENCES app_user (id),
    item_type       VARCHAR(10) NOT NULL CHECK (item_type IN ('TASK','EVENT')),
    item_id         UUID        NOT NULL,
    occurrence_date DATE        NOT NULL,
    status          VARCHAR(12) NOT NULL,
    completed_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    version         BIGINT      NOT NULL DEFAULT 0,
    UNIQUE (item_type, item_id, occurrence_date)
);
CREATE INDEX ix_occurrence_user_date ON occurrence_state (user_id, occurrence_date);

-- Obrigação financeira recorrente: gera previsões calculadas; a transação só nasce quando a ocorrência é liquidada.
CREATE TABLE recurring_template (
    id                 UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id            UUID           NOT NULL REFERENCES app_user (id),
    description        VARCHAR(120)   NOT NULL,
    type               VARCHAR(10)    NOT NULL CHECK (type IN ('INCOME','EXPENSE')),
    amount             NUMERIC(15, 2) NOT NULL CHECK (amount > 0),
    account_id         UUID           NOT NULL REFERENCES account (id),
    category_id        UUID           REFERENCES category (id),
    payment_method_id  UUID           REFERENCES payment_method (id),
    recurrence_rule_id UUID           NOT NULL REFERENCES recurrence_rule (id),
    active             BOOLEAN        NOT NULL DEFAULT TRUE,
    notes              VARCHAR(500),
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version            BIGINT         NOT NULL DEFAULT 0
);
