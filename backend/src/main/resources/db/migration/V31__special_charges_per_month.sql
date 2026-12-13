-- FT2 (MB-004): a flat can get several special charges in a month. Only maintenance bills
-- stay one per flat per month (bill generation relies on that to skip existing bills).
ALTER TABLE bills DROP CONSTRAINT bills_flat_billing_month_key;
CREATE UNIQUE INDEX bills_flat_month_maintenance_key ON bills (flat_id, billing_month) WHERE bill_type = 'MAINTENANCE';
