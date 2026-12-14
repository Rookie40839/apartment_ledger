import React, { useState } from 'react';
import { Button } from './ui/Button';
import { pushState } from '../services/pwa';
import { WebPushError, browserInfo, disableWebPush, enableWebPush, hasPushApi, pushRegistered, webPushConfigured } from '../services/webPush';

const currentState = () =>
  pushState(browserInfo(), {
    hasPushApi: hasPushApi(),
    configured: webPushConfigured(),
    permission: typeof Notification === 'undefined' ? 'default' : Notification.permission,
    registered: pushRegistered(),
  });

/** WB4: turn on push for this browser. Permission is asked only when the person taps the button. */
export const PushOptIn: React.FC = () => {
  const [state, setState] = useState(currentState);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  if (state === 'unsupported' || state === 'not-configured') return null;

  const turnOn = async () => {
    setBusy(true);
    setError('');
    try {
      await enableWebPush();
    } catch (e) {
      setError(e instanceof WebPushError ? e.message : 'Could not turn on notifications. Please try again.');
    } finally {
      setBusy(false);
      setState(currentState());
    }
  };
  const turnOff = async () => {
    setBusy(true);
    await disableWebPush();
    setBusy(false);
    setState(currentState());
  };

  const text = {
    'needs-home-screen': 'To get notifications on iPhone, add ApartmentLedger to your Home Screen (Share, then Add to Home Screen) and open it from there. Until then you still get emails.',
    blocked: 'Notifications are blocked for this site. Allow them in your browser settings to get them here. You still get emails.',
    ask: 'Get bills, payment receipts and helpdesk updates as notifications on this device. You still get emails.',
    on: 'Notifications are on for this device.',
  }[state];

  return (
    <div className="flex flex-wrap items-center gap-3 rounded-[var(--radius-card)] border border-[var(--color-border)] bg-[var(--color-surface)] p-4">
      <p className="flex-1 min-w-[14rem] text-sm text-[var(--color-text)]">{text}</p>
      {state === 'ask' && <Button onClick={turnOn} isLoading={busy}>Turn on notifications</Button>}
      {state === 'on' && <Button variant="secondary" onClick={turnOff} isLoading={busy}>Turn off</Button>}
      {error && <p role="alert" className="w-full text-sm text-[var(--color-danger)]">{error}</p>}
    </div>
  );
};
