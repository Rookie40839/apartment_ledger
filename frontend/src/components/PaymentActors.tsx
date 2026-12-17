import React from 'react';
import { actorName, reviewOf, type PaymentActor, type WithActors } from '../services/paymentActors';

const Person: React.FC<{ by?: PaymentActor | null }> = ({ by }) => (
  <>
    <span className="block">{actorName(by)}</span>
    {by?.at && (
      <span className="block text-xs text-[var(--color-neutral-600)]">
        {new Date(by.at).toLocaleString('en-IN', { dateStyle: 'short', timeStyle: 'short' })}
      </span>
    )}
  </>
);

/** V3: the name, role and time of whoever entered a payment. */
export const EnteredBy: React.FC<{ payment: WithActors }> = ({ payment }) => <Person by={payment.enteredBy} />;

/** V3: who confirmed or rejected it; a dash while it waits. */
export const ConfirmedBy: React.FC<{ payment: WithActors }> = ({ payment }) => {
  const review = reviewOf(payment);
  if (!review) return <>-</>;
  return (
    <>
      {review.rejected && <span className="block text-xs text-[var(--color-danger)]">Rejected by</span>}
      <Person by={review.by} />
    </>
  );
};
