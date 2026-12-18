import React, { useState } from 'react';
import { type ConfirmPreview, dayLabel, reviewLines } from '../services/confirmPreview';
import { Button } from './ui/Button';
import { Alert } from './ui/Kit';
import { Modal } from './ui/Modal';

/** L1: shown before a confirm or record that changes more than the payment itself. */
export const PaymentReview: React.FC<{
  preview: ConfirmPreview | null;
  title: string;
  verb: 'Confirming' | 'Recording';
  /** L2: named in the credit line. */
  flat?: string;
  action: string;
  onClose: () => void;
  onConfirm: (preview: ConfirmPreview) => Promise<void>;
}> = ({ preview, title, verb, flat, action, onClose, onConfirm }) => {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const go = async () => {
    setBusy(true);
    setError('');
    try {
      await onConfirm(preview!);
      onClose();
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Modal isOpen={!!preview} onClose={() => !busy && onClose()} title={title}>
      {preview && (
        <div className="space-y-4">
          {error && <Alert>{error}</Alert>}
          <p>
            Paid on <strong>{dayLabel(preview.paymentDate)}</strong>. {reviewLines(preview, verb, flat).join(' ')}
          </p>
          <p className="text-sm text-[var(--color-neutral-600)]">Check this date on the bank statement.</p>
          <div className="flex justify-end gap-2">
            <Button type="button" variant="ghost" onClick={onClose} disabled={busy}>Cancel</Button>
            <Button type="button" isLoading={busy} onClick={go}>{action}</Button>
          </div>
        </div>
      )}
    </Modal>
  );
};
