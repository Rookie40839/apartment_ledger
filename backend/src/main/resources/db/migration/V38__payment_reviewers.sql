-- V3: an offline payment recorded by the committee is confirmed by the person who records it. From now on
-- the code stores that in reviewed_by and reviewed_at; fill them in for the payments recorded before.

-- FORCE ROW LEVEL SECURITY applies to the table owner too: without this the update would see no rows (see V27).
SET LOCAL app.rls_bypass = 'on';

-- Left empty on purpose: online and advance-credit payments (the system made them), and payments that were held
-- as possible duplicates and confirmed before V36 added reviewed_by. Their reviewer was not stored, and may not be
-- the person who recorded them.
UPDATE payments
   SET reviewed_by = recorded_by, reviewed_at = created_at
 WHERE status = 'CONFIRMED'
   AND reviewed_by IS NULL
   AND recorded_by IS NOT NULL
   AND submitted_by IS NULL
   AND razorpay_payment_id IS NULL
   AND payment_method NOT IN ('ONLINE', 'ADVANCE')
   AND COALESCE(notes, '') NOT LIKE '%[Confirmed after review]%';
