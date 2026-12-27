-- Block A and block B can each have a flat 101. Every existing row already satisfies the new rule.
ALTER TABLE flats DROP CONSTRAINT flats_society_flat_key;
CREATE UNIQUE INDEX flats_society_block_flat_key
    ON flats (society_id, UPPER(BTRIM(COALESCE(block, ''))), flat_number);
