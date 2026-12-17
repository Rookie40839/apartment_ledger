-- W2: backstop for the bill row locks. A write from a stale copy of a bill is refused, not applied.
ALTER TABLE bills ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
