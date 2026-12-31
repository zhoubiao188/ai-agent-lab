CREATE TABLE refund (
    id UUID PRIMARY KEY,
    amount_cents BIGINT NOT NULL CHECK (amount_cents > 0),
    outcome VARCHAR(16) NOT NULL
);
