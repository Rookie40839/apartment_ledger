/**
 * V3: who entered a payment and who confirmed or rejected it, as the admin screens show it.
 * The server decides both (PaymentAuditTrail). Pure, so unit-tested.
 */
export interface PaymentActor {
  name?: string | null;
  /** RESIDENT, ADMIN, ACCOUNTANT, SUPER_ADMIN; empty when the system did it. */
  role?: string | null;
  at?: string | null;
}

export interface WithActors {
  status?: string;
  enteredBy?: PaymentActor | null;
  confirmedBy?: PaymentActor | null;
  rejectedBy?: PaymentActor | null;
}

/** "Asha Rao (Super admin)". An old payment may have nobody stored, and that is said, not guessed. */
export const actorName = (a?: PaymentActor | null): string => {
  if (!a?.name) return 'Not recorded';
  if (!a.role) return a.name;
  const role = a.role.replace(/_/g, ' ').toLowerCase();
  return `${a.name} (${role[0].toUpperCase()}${role.slice(1)})`;
};

/** The decision on a payment, or null while it still waits for one. */
export const reviewOf = (p: WithActors): { rejected: boolean; by?: PaymentActor | null } | null =>
  p.status === 'CONFIRMED' ? { rejected: false, by: p.confirmedBy } : p.status === 'FAILED' ? { rejected: true, by: p.rejectedBy } : null;
