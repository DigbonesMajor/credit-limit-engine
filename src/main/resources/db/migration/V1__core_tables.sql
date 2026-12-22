CREATE TABLE country (
    code text PRIMARY KEY CHECK (code ~ '^[A-Z]{2}$'),
    name text NOT NULL
);

CREATE TABLE customer_group (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    external_ref text   NOT NULL UNIQUE,
    name         text   NOT NULL
);

CREATE TABLE customer (
    id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    external_ref text   NOT NULL UNIQUE,
    group_id     bigint REFERENCES customer_group,
    country_code text   NOT NULL REFERENCES country
);

-- Limits are locked in this order.
CREATE TYPE limit_level AS ENUM ('CUSTOMER', 'GROUP', 'COUNTRY');

-- Exposure may exceed limit_amount after a limit cut or a late correction,
-- so there is deliberately no constraint between them.
CREATE TABLE credit_limit (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    level           limit_level NOT NULL,
    customer_id     bigint      UNIQUE REFERENCES customer,
    group_id        bigint      UNIQUE REFERENCES customer_group,
    country_code    text        UNIQUE REFERENCES country,
    currency        text        NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    limit_amount    bigint      NOT NULL CHECK (limit_amount >= 0),
    reserved_amount bigint      NOT NULL DEFAULT 0 CHECK (reserved_amount >= 0),
    utilised_amount bigint      NOT NULL DEFAULT 0 CHECK (utilised_amount >= 0),
    seq             bigint      NOT NULL DEFAULT 0,
    status          text        NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),

    CONSTRAINT credit_limit_single_owner
        CHECK (num_nonnulls(customer_id, group_id, country_code) = 1),
    CONSTRAINT credit_limit_owner_matches_level
        CHECK (CASE level
                   WHEN 'CUSTOMER' THEN customer_id IS NOT NULL
                   WHEN 'GROUP' THEN group_id IS NOT NULL
                   WHEN 'COUNTRY' THEN country_code IS NOT NULL
               END)
);

CREATE TABLE decision (
    id          uuid        PRIMARY KEY DEFAULT uuidv7(),
    client_id   text        NOT NULL,
    customer_id bigint      NOT NULL REFERENCES customer,
    amount      bigint      NOT NULL CHECK (amount > 0),
    currency    text        NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    outcome     text        NOT NULL CHECK (outcome IN ('APPROVED', 'REJECTED')),
    reason_code text,
    decided_at  timestamptz NOT NULL DEFAULT clock_timestamp(),

    CONSTRAINT decision_reason_only_when_rejected
        CHECK ((outcome = 'REJECTED') = (reason_code IS NOT NULL))
);

CREATE TABLE decision_check (
    decision_id     uuid    NOT NULL REFERENCES decision,
    limit_id        bigint  NOT NULL REFERENCES credit_limit,
    limit_amount    bigint  NOT NULL,
    reserved_before bigint  NOT NULL,
    utilised_before bigint  NOT NULL,
    limit_seq       bigint  NOT NULL,
    passed          boolean NOT NULL,

    PRIMARY KEY (decision_id, limit_id)
);

CREATE TABLE reservation (
    id               uuid        PRIMARY KEY DEFAULT uuidv7(),
    decision_id      uuid        NOT NULL UNIQUE REFERENCES decision,
    customer_id      bigint      NOT NULL REFERENCES customer,
    amount           bigint      NOT NULL CHECK (amount > 0),
    confirmed_amount bigint      NOT NULL DEFAULT 0,
    currency         text        NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    status           text        NOT NULL DEFAULT 'HELD'
        CHECK (status IN ('HELD', 'CONFIRMED', 'RELEASED', 'EXPIRED')),
    expires_at       timestamptz NOT NULL,
    closed_at        timestamptz,

    CONSTRAINT reservation_confirmed_within_held
        CHECK (confirmed_amount BETWEEN 0 AND amount),
    CONSTRAINT reservation_confirmed_amount_matches_status
        CHECK ((status = 'CONFIRMED') = (confirmed_amount > 0)),
    CONSTRAINT reservation_closed_at_matches_status
        CHECK ((status = 'HELD') = (closed_at IS NULL))
);
