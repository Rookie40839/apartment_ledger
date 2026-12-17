-- W7 (the open part of V2): payments the committee records by hand now carry their UTR in utr_normalized, so the
-- unique index payments_society_utr_key covers them. Old rows get it too, except where one UTR is on several
-- payments: those were accepted at the time and stay as they are (PaymentService still sees them by reference_id).
SET LOCAL app.rls_bypass = 'on';

WITH typed AS (
    SELECT id, society_id, upper(regexp_replace(reference_id, '\s', '', 'g')) AS utr
      FROM payments
     WHERE submission_id IS NULL AND submitted_by IS NULL AND utr_normalized IS NULL
       AND payment_method IN ('UPI', 'NEFT', 'BANK_TRANSFER', 'CHEQUE')
       AND status IN ('CONFIRMED', 'FLAGGED')
       AND upper(regexp_replace(reference_id, '\s', '', 'g')) ~ '^[A-Z0-9]{6,30}$'
), single AS (
    SELECT min(id::text)::uuid AS id, society_id, utr FROM typed GROUP BY society_id, utr HAVING count(*) = 1
)
UPDATE payments p
   SET utr_normalized = s.utr
  FROM single s
 WHERE p.id = s.id
   AND NOT EXISTS (SELECT 1 FROM payments o WHERE o.society_id = s.society_id AND o.utr_normalized = s.utr);
