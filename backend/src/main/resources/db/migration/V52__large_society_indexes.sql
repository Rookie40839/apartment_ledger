-- Reads by flat and by resident had no index, so each one scanned the rows of every society.
CREATE INDEX bills_flat_id_idx ON bills (flat_id, billing_month DESC);
CREATE INDEX payments_flat_id_idx ON payments (flat_id, payment_date DESC);
CREATE INDEX payments_society_id_idx ON payments (society_id, payment_date DESC);
CREATE INDEX complaints_resident_id_idx ON complaints (resident_id, created_at DESC);
