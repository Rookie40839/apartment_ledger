-- V4: the first night a late fee was due but not added, because a payment for the bill was waiting for the
-- committee. Cleared when the fee is added, or when the payment turns out to have been made before that night.
ALTER TABLE bills ADD COLUMN late_fee_skipped_on DATE NULL;
