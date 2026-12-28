CREATE TABLE idempotency_record (
    client_id         text        NOT NULL,
    idempotency_key   text        NOT NULL CHECK (char_length(idempotency_key) BETWEEN 1 AND 255),
    operation         text        NOT NULL,
    request_hash      bytea       NOT NULL CHECK (octet_length(request_hash) = 32),
    response_status   integer,
    response_location text,
    response_body     text,
    created_at        timestamptz NOT NULL DEFAULT now(),

    PRIMARY KEY (client_id, idempotency_key)
);

CREATE INDEX idempotency_record_created_at_idx ON idempotency_record (created_at);
