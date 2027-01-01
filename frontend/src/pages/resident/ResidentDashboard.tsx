import React, { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { CalendarDays, Copy, CreditCard, FileText, MessagesSquare, Pencil, ReceiptText, Download } from 'lucide-react';
import api from '../../services/api';
import { useAuth } from '../../contexts/AuthContext';
import { dues, monthLabel, saveBlob, type Payment } from '../../services/dues';
import { billSubmission, isPayable, type BillSubmission } from '../../services/utrPayment';
import { methodLabel, wholeRupees } from '../../services/format';
import { apiMessage } from '../../services/errors';
import { useMe } from '../../hooks/useMe';
import { CountUp, Entrance } from '../../components/ui/motion';
import { HeroCard, IconTile, QuickAction, SectionHeader, Surface } from '../../components/ui/Design';
import { MyWindow } from '../../components/MyWindow';
import { Alert, Pill } from '../../components/ui/Kit';

interface ResidentDashboardData {
  totalUnpaidAmount: number;
  pendingComplaints: number;
  upcomingMeetings: number;
  unreadNotices: number;
  aptCode?: string | null;
  flatLabel?: string | null;
  overdueAmountPaise?: number;
  overdueBillCount?: number;
  oldestOverdueBill?: { billId: string; billingMonth: string; dueDate: string; outstandingPaise: number; daysOverdue: number } | null;
  nextMeeting?: { id: string; title: string; scheduledAt: string; venue?: string | null; myRsvp?: string | null } | null;
  latestNotices?: { id: string; title: string; urgent: boolean; createdAt: string }[];
}

const RSVP: ReadonlyArray<readonly [string, string]> = [['ATTENDING', 'Attending'], ['MAYBE', 'Maybe'], ['NOT_ATTENDING', 'Not going']];

const day = (iso: string) => new Date(iso).toLocaleDateString('en-IN', { day: 'numeric', month: 'short' });

/** "5d 23h 59m" until a time, or null once it has passed. */
const countdown = (iso: string, now: number) => {
  const ms = new Date(iso).getTime() - now;
  if (ms <= 0) return null;
  const m = Math.floor(ms / 60000);
  return `${Math.floor(m / 1440)}d ${Math.floor((m % 1440) / 60)}h ${m % 60}m`;
};

export const ResidentDashboard: React.FC = () => {
  const { token } = useAuth();
  const [data, setData] = useState<ResidentDashboardData | null>(null);
  const me = useMe();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [submissions, setSubmissions] = useState<{ billId: string; month: string; state: BillSubmission }[]>([]);
  const [payments, setPayments] = useState<Payment[]>([]);
  const [rsvp, setRsvp] = useState<string | null>(null);
  const [rsvpError, setRsvpError] = useState('');
  const [copied, setCopied] = useState(false);
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    const t = window.setInterval(() => setNow(Date.now()), 60000);
    return () => window.clearInterval(t);
  }, []);

  useEffect(() => {
    const fetchDashboardData = async () => {
      try {
        const response = await api.get<ResidentDashboardData>('/dashboard/resident');
        setData(response.data);
        setRsvp(response.data.nextMeeting?.myRsvp ?? null);
      } catch (err) {
        console.error('Failed to fetch dashboard data', err);
        setError('Failed to load dashboard data. Please try again.');
      } finally {
        setLoading(false);
      }
    };

    // Only extra lines on the dues card: if this fails, the card still shows the total.
    const fetchSubmissions = async () => {
      try {
        const [bills, pays] = await Promise.all([dues.bills(), dues.payments()]);
        setPayments(pays);
        setSubmissions(bills.filter(isPayable).flatMap((b) => {
          const state = billSubmission(b.id, pays);
          return state ? [{ billId: b.id, month: monthLabel(b.billingMonth), state }] : [];
        }));
      } catch (err) {
        console.error('Failed to fetch submitted payments', err);
      }
    };

    if (token) {
      fetchDashboardData();
      fetchSubmissions();
    }
  }, [token]);

  if (loading) {
    return (
      <div className="flex items-center justify-center h-64">
        <div className="animate-spin rounded-full h-10 w-10 border-2 border-[var(--color-action-soft)] border-t-[var(--color-action)]" />
      </div>
    );
  }

  if (error || !data) return <Alert>{error ?? 'Failed to load dashboard data. Please try again.'}</Alert>;

  const firstName = (me?.fullName ?? '').split(/\s+/)[0];
  const overdue = (data.overdueAmountPaise ?? 0) > 0;
  const oldest = data.oldestOverdueBill;
  const confirmed = payments.filter((p) => p.status === 'CONFIRMED').slice(0, 3);
  const meeting = data.nextMeeting;
  const left = meeting ? countdown(meeting.scheduledAt, now) : null;

  const copyCode = async () => {
    if (!data.aptCode) return;
    try {
      await navigator.clipboard.writeText(data.aptCode);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1500);
    } catch {
      // Clipboard blocked: the code is still on screen.
    }
  };

  const answer = async (r: string) => {
    if (!meeting) return;
    setRsvpError('');
    try {
      await api.post(`/community/resident/meetings/${meeting.id}/rsvp`, { response: r });
      setRsvp(r);
    } catch (err) {
      setRsvpError(`Could not save your reply. ${apiMessage(err)}`);
    }
  };

  const receipt = async (p: Payment) => {
    try {
      saveBlob(await dues.receiptPdf(p.id), `receipt-${p.id}.pdf`);
    } catch {
      // The dues page shows the same receipt with its error message.
    }
  };

  return (
    <div className="space-y-6">
      <Entrance>
        <h1 className="text-[30px] sm:text-[34px] font-bold leading-[1.1] tracking-[-0.8px] text-[var(--color-text)]">
          Welcome back{firstName ? `, ${firstName}` : ''}!
        </h1>
        <p className="mt-1.5 text-[15px] text-[var(--color-text-muted)]">
          {[data.flatLabel && `Flat ${data.flatLabel}`, me?.societyName].filter(Boolean).join(' · ') || 'Here is what is happening in your society today.'}
        </p>
      </Entrance>

      <div className="grid gap-4 lg:grid-cols-[1.4fr_1fr]">
        {overdue ? (
          <HeroCard
            overdue
            i={1}
            eyebrow="Overdue, please pay today"
            aside={<MyWindow label={data.flatLabel} paid={false} />}
            amount={<CountUp value={data.overdueAmountPaise ?? 0} format={(n) => wholeRupees(n)} />}
            sub={
              oldest
                ? `Your ${new Date(oldest.billingMonth).toLocaleDateString('en-IN', { month: 'long' })} bill was due on ${day(oldest.dueDate)}.${
                    (data.overdueBillCount ?? 0) > 1 ? ` ${data.overdueBillCount} bills are overdue in all.` : ''
                  }`
                : undefined
            }
          >
            <Link to="/resident/dues" className="mt-4 inline-flex items-center h-12 px-5 rounded-[var(--radius-button)] bg-[var(--lw-lit)] text-[var(--color-ink)] text-[15px] font-bold hover:bg-[#FFD77A] transition-colors">
              {data.flatLabel ? `Pay and light up ${data.flatLabel}` : 'Pay now'}
            </Link>
          </HeroCard>
        ) : (
          <HeroCard
            i={1}
            eyebrow="Amount due"
            amount={<CountUp value={data.totalUnpaidAmount} format={(n) => wholeRupees(n)} />}
            sub={data.totalUnpaidAmount > 0 ? 'Not overdue yet.' : "You're all paid up, so your light is on."}
            aside={<MyWindow label={data.flatLabel} paid={data.totalUnpaidAmount <= 0} />}
            link={data.totalUnpaidAmount > 0 ? { label: 'View dues', to: '/resident/dues' } : undefined}
          />
        )}

        {data.aptCode && (
          <Entrance i={2}>
            <button
              type="button"
              onClick={copyCode}
              className="lw-dark w-full h-full text-left rounded-[18px] bg-[var(--lw-wall)] p-5 sm:p-7 text-white card-hover"
            >
              <p className="text-[15px] text-white/75">Your apartment code</p>
              <p className="mt-3 mono text-[30px] sm:text-[34px] text-[var(--lw-lit)] tracking-[2px]">{data.aptCode}</p>
              {data.flatLabel && <p className="mt-1 text-sm text-white/80">Flat {data.flatLabel}</p>}
              <p className="mt-4 inline-flex items-center gap-1.5 text-xs text-white/70">
                <Copy size={13} /> {copied ? 'Copied' : 'Tap to copy your code'}
              </p>
            </button>
          </Entrance>
        )}
      </div>

      {submissions.length > 0 && (
        <Surface i={3}>
          <ul className="space-y-1.5 text-sm">
            {submissions.map(({ billId, month, state }) => (
              <li key={billId}>
                {state.kind === 'submitted' ? (
                  <span className="text-[#6B5A1E]">{month}: Payment submitted, waiting for your committee to confirm it.</span>
                ) : (
                  <span className="text-[var(--color-danger)]">
                    {month}: Rejected: {state.note}{' '}
                    <Link to={`/resident/dues/${billId}`} className="font-semibold underline">Submit again</Link>
                  </span>
                )}
              </li>
            ))}
          </ul>
        </Surface>
      )}

      <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
        <QuickAction i={3} icon={CreditCard} label="Pay dues" to="/resident/dues" />
        <QuickAction i={4} icon={Pencil} label="Raise complaint" to="/resident/complaints" tone="amber" />
        <QuickAction i={5} icon={FileText} label="Documents" to="/resident/documents" tone="blue" />
        <QuickAction i={6} icon={MessagesSquare} label="Community" to="/resident/community" tone="dark" />
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        {meeting && (
          <Surface i={7}>
            <div className="flex gap-3">
              <IconTile icon={CalendarDays} tone="blue" />
              <div className="min-w-0">
                <p className="eyebrow truncate">Next meeting{meeting.venue ? ` · ${meeting.venue}` : ''}</p>
                <p className="mt-1 text-[16px] font-semibold text-[var(--color-text)]">{meeting.title}</p>
                <p className="text-[13px] text-[var(--color-text-muted)]">
                  {new Date(meeting.scheduledAt).toLocaleString('en-IN', { weekday: 'short', day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' })}
                </p>
              </div>
            </div>
            <div className="mt-4 pt-4 border-t border-[var(--color-border)] flex flex-wrap items-center justify-between gap-3">
              <p className="text-[13px] text-[var(--color-text-muted)]">
                {left ? <>Starts in <span className="font-semibold text-[var(--color-text)] tnum">{left}</span></> : 'Starting now'}
              </p>
              <div className="flex flex-wrap gap-2">
                {RSVP.map(([key, label]) => (
                  <button
                    key={key}
                    type="button"
                    onClick={() => answer(key)}
                    className={`h-9 px-3.5 rounded-full border text-[13px] font-medium transition-colors ${
                      rsvp === key ? 'bg-[var(--color-ink)] border-[var(--color-ink)] text-white' : 'bg-[var(--color-surface)] border-[var(--color-border)] hover:bg-[var(--color-page)]'
                    }`}
                  >
                    {label}
                  </button>
                ))}
              </div>
            </div>
            {rsvpError && <p className="mt-2 text-xs text-[var(--color-danger)]" role="alert">{rsvpError}</p>}
          </Surface>
        )}

        <Surface i={8}>
          <div className="flex items-center justify-between gap-3">
            <div>
              <p className="text-[13px] text-[var(--color-text-muted)]">Open complaints</p>
              <p className="mt-1 text-[28px] font-bold leading-tight"><CountUp value={data.pendingComplaints} /></p>
              <p className="text-xs text-[var(--color-text-muted)]">
                {data.unreadNotices} unread notice{data.unreadNotices === 1 ? '' : 's'} · {data.upcomingMeetings} upcoming meeting{data.upcomingMeetings === 1 ? '' : 's'}
              </p>
            </div>
            <Link to="/resident/complaints" className="h-10 px-4 inline-flex items-center rounded-[var(--radius-button)] border border-[var(--color-border)] text-sm font-semibold hover:bg-[var(--color-page)]">
              View
            </Link>
          </div>
        </Surface>
      </div>

      {(data.latestNotices?.length ?? 0) > 0 && (
        <section>
          <SectionHeader title="Latest notices" action="View all" to="/resident/community" />
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {data.latestNotices!.map((n, i) => (
              <Entrance key={n.id} i={9 + i}>
                <Link to="/resident/community" className="card card-hover block h-full p-4">
                  <div className="flex items-center justify-between gap-2">
                    {n.urgent ? <Pill tone="red">Urgent</Pill> : <Pill tone="grey">Notice</Pill>}
                    {now - new Date(n.createdAt).getTime() < 3 * 864e5 && (
                      <span className="h-6 px-2 rounded-md bg-[var(--color-ink)] text-white text-[11px] font-semibold grid place-items-center">New</span>
                    )}
                  </div>
                  <p className="mt-3 text-[15px] font-semibold text-[var(--color-text)] leading-snug">{n.title}</p>
                  <p className="mt-1 text-xs text-[var(--color-text-muted)]">{day(n.createdAt)}</p>
                </Link>
              </Entrance>
            ))}
          </div>
        </section>
      )}

      {confirmed.length > 0 && (
        <section>
          <SectionHeader title="Recent payments" action="Dues" to="/resident/dues" />
          <Surface i={12} padded={false}>
            <ul className="divide-y divide-[var(--color-border)]">
              {confirmed.map((p) => (
                <li key={p.id} className="flex items-center gap-3 px-4 py-3.5">
                  <IconTile icon={ReceiptText} tone="green" size={38} />
                  <div className="flex-1 min-w-0">
                    <p className="text-[15px] font-semibold tnum">{wholeRupees(p.amountPaise)}</p>
                    <p className="text-xs text-[var(--color-text-muted)]">
                      {[p.paymentDate && new Date(p.paymentDate).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }), methodLabel(p.paymentMethod)].filter(Boolean).join(' · ')}
                    </p>
                  </div>
                  <Pill tone="green">Paid</Pill>
                  <button type="button" onClick={() => receipt(p)} aria-label="Download receipt" className="p-2 rounded-lg text-[var(--color-text-muted)] hover:bg-[var(--color-page)] hover:text-[var(--color-text)]">
                    <Download size={18} />
                  </button>
                </li>
              ))}
            </ul>
          </Surface>
        </section>
      )}
    </div>
  );
};
