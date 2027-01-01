import React, { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertTriangle, BadgeCheck, CalendarPlus, ChevronRight, CreditCard, FilePlus2, FileText, Megaphone, Receipt, UserCog, Wallet, Wrench,
} from 'lucide-react';
import type { components } from '../../api/types';
import api from '../../services/api';
import { useAuth } from '../../contexts/AuthContext';
import { FLAGGED_ROUTE, TO_CONFIRM_ROUTE } from '../../services/notificationLinks';
import type { PaymentDetails } from '../../services/paymentDetails';
import { canEditPaymentDetails, canManageCommunity, canWriteAccounts } from '../../services/permissions';
import { compactRupees, wholeRupees } from '../../services/format';
import { AnimatedBar, CountUp, Entrance } from '../../components/ui/motion';
import { ActionRow, PageHeader, QuickAction, SectionHeader, StatTile, Surface } from '../../components/ui/Design';
import { Alert } from '../../components/ui/Kit';
import { FlatBuilding } from '../../components/FlatBuilding';
import type { FlatLight } from '../../services/building';

type AdminDashboardData = components['schemas']['AdminDashboardResponse'];

interface ExpenseCategory {
  id: string;
  name: string;
  spentThisMonthPaise?: number;
  monthlyBudgetPaise?: number | null;
  overBudget?: boolean;
}

const shortMonth = (iso?: string) => (iso ? new Date(iso).toLocaleDateString('en-IN', { month: 'short' }) : '');

/** Expected (green) and collected (gold) bars for the last six months, growing in on load. */
const TrendBars: React.FC<{ points: NonNullable<AdminDashboardData['collectionTrend']> }> = ({ points }) => {
  const max = Math.max(1, ...points.map((p) => Math.max(p.expectedPaise ?? 0, p.collectedPaise ?? 0)));
  return (
    <div>
      <div className="flex items-end gap-3 h-44 pt-2" role="img" aria-label="Collections for the last six months">
        {points.map((p, i) => (
          <div key={p.month} className="flex-1 flex flex-col items-center gap-2 h-full justify-end">
            <div className="w-full flex items-end justify-center gap-1 h-full">
              {[['expectedPaise', 'bg-[var(--color-primary-200)]'], ['collectedPaise', 'bg-[var(--lw-lit)]']].map(([k, cls], j) => (
                <span
                  key={k}
                  className={`w-full max-w-[18px] rounded-t-[5px] ${cls} al-bar-y`}
                  style={{ height: `${((p[k as 'expectedPaise'] ?? 0) / max) * 100}%`, ['--al-i' as string]: i * 2 + j } as React.CSSProperties}
                  title={`${shortMonth(p.month)} ${j ? 'collected' : 'expected'}: ${wholeRupees(p[k as 'expectedPaise'] ?? 0)}`}
                />
              ))}
            </div>
            <span className="text-[11px] text-[var(--color-text-muted)]">{shortMonth(p.month)}</span>
          </div>
        ))}
      </div>
      <div className="mt-3 flex gap-4 text-xs text-[var(--color-text-muted)]">
        <span className="inline-flex items-center gap-1.5"><span className="w-2.5 h-2.5 rounded-sm bg-[var(--color-primary-200)]" /> Expected</span>
        <span className="inline-flex items-center gap-1.5"><span className="w-2.5 h-2.5 rounded-sm bg-[var(--lw-lit)]" /> Collected</span>
      </div>
    </div>
  );
};

const AGEING_COLOURS = ['var(--color-action)', 'var(--color-warning)', '#D98A3D', 'var(--color-danger)'];

/** The ageing donut: each slice sweeps in. */
const AgeingDonut: React.FC<{ ageing: NonNullable<AdminDashboardData['ageing']> }> = ({ ageing }) => {
  const a = ageing as Record<string, number | undefined>;
  const slices = [
    ['0-30 days', a.days0to30 ?? 0],
    ['31-60 days', a.days31to60 ?? 0],
    ['61-90 days', a.days61to90 ?? 0],
    ['90+ days', a.days90plus ?? 0],
  ] as const;
  const total = slices.reduce((s, [, v]) => s + v, 0);
  const r = 52;
  const c = 2 * Math.PI * r;
  let offset = 0;
  return (
    <div className="flex flex-wrap items-center gap-6">
      <svg viewBox="0 0 140 140" className="w-40 h-40 -rotate-90" role="img" aria-label="Outstanding by ageing">
        <circle cx="70" cy="70" r={r} fill="none" stroke="var(--color-neutral-100)" strokeWidth="22" />
        {total > 0 &&
          slices.map(([label, v], i) => {
            const len = (v / total) * c;
            const el = (
              <circle
                key={label}
                cx="70"
                cy="70"
                r={r}
                fill="none"
                stroke={AGEING_COLOURS[i]}
                strokeWidth="22"
                strokeDasharray={`${len} ${c - len}`}
                strokeDashoffset={-offset}
                className="transition-[stroke-dasharray] duration-700"
              />
            );
            offset += len;
            return el;
          })}
      </svg>
      <ul className="space-y-2 text-sm min-w-[150px]">
        {slices.map(([label, v], i) => (
          <li key={label} className="flex items-center gap-2">
            <span className="w-2.5 h-2.5 rounded-full" style={{ background: AGEING_COLOURS[i] }} />
            <span className="flex-1 text-[var(--color-text-muted)]">{label}</span>
            <span className="font-semibold tnum">{compactRupees(v)}</span>
          </li>
        ))}
      </ul>
    </div>
  );
};

export const AdminDashboard: React.FC = () => {
  const { token, role } = useAuth();
  const [data, setData] = useState<AdminDashboardData | null>(null);
  const [cats, setCats] = useState<ExpenseCategory[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  // null until it loads, and if it fails: the figures beside it still show.
  const [lights, setLights] = useState<FlatLight[] | null>(null);
  const [noPaymentDetails, setNoPaymentDetails] = useState(false);

  useEffect(() => {
    const fetchDashboardData = async () => {
      try {
        const response = await api.get('/dashboard/admin');
        setData(response.data);
      } catch (err) {
        console.error('Failed to fetch dashboard data', err);
        setError('Failed to load dashboard data. Please try again.');
      } finally {
        setLoading(false);
      }
    };

    // Only a reminder: if this fails, the dashboard still works.
    const fetchPaymentDetails = async () => {
      try {
        const { data } = await api.get<PaymentDetails>('/admin/settings/payment-details');
        setNoPaymentDetails(data.configured === false);
      } catch (err) {
        console.error('Failed to fetch payment details', err);
      }
    };

    if (token) {
      fetchDashboardData();
      fetchPaymentDetails();
      api.get<FlatLight[]>('/dashboard/admin/flats').then((r) => setLights(r.data)).catch((err) => console.error('Failed to fetch flats', err));
      api.get<ExpenseCategory[]>('/admin/accounting/expenses/categories').then((r) => setCats(r.data)).catch(() => {});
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

  const billed = data.monthBilledPaise ?? 0;
  const collected = data.monthCollectedPaise ?? 0;
  const month = new Date().toLocaleDateString('en-IN', { month: 'long', year: 'numeric' });
  const pct = billed > 0 ? Math.round((collected / billed) * 100) : 0;
  const spent = cats.filter((c) => (c.spentThisMonthPaise ?? 0) > 0).sort((a, b) => (b.spentThisMonthPaise ?? 0) - (a.spentThisMonthPaise ?? 0));
  const maxSpent = Math.max(1, ...spent.map((c) => Math.max(c.spentThisMonthPaise ?? 0, c.monthlyBudgetPaise ?? 0)));
  const over = spent.find((c) => c.overBudget);
  const pending = [
    (data.submittedPayments ?? 0) > 0 && { icon: BadgeCheck, tone: 'green' as const, title: `${data.submittedPayments} payment${data.submittedPayments === 1 ? '' : 's'} to confirm`, sub: 'Residents entered a UTR', to: TO_CONFIRM_ROUTE },
    (data.billsNotGenerated ?? 0) > 0 && { icon: FileText, tone: 'amber' as const, title: `${data.billsNotGenerated} bill${data.billsNotGenerated === 1 ? '' : 's'} not generated`, sub: `Flats without a bill for ${month}`, to: '/admin/billing/generate' },
    (data.unassignedComplaints ?? 0) > 0 && { icon: Wrench, tone: 'red' as const, title: `${data.unassignedComplaints} unassigned complaint${data.unassignedComplaints === 1 ? '' : 's'}`, sub: 'Nobody is working on it yet', to: '/admin/helpdesk' },
    (data.flaggedPayments ?? 0) > 0 && { icon: AlertTriangle, tone: 'red' as const, title: `${data.flaggedPayments} flagged payment${data.flaggedPayments === 1 ? '' : 's'}`, sub: 'Check before confirming', to: FLAGGED_ROUTE },
    (data.pendingApprovalCount ?? 0) > 0 && { icon: UserCog, tone: 'blue' as const, title: `${data.pendingApprovalCount} registration${data.pendingApprovalCount === 1 ? '' : 's'} to approve`, sub: 'New residents waiting', to: '/admin/approvals' },
  ].filter(Boolean) as { icon: typeof FileText; tone: 'green' | 'amber' | 'red' | 'blue'; title: string; sub: string; to: string }[];

  const flatsIn = (state: FlatLight['state']) => (lights ?? []).filter((f) => f.state === state).length.toLocaleString('en-IN');

  const lastMonth = data.expensesLastMonthPaise ?? 0;
  const thisMonth = data.expensesThisMonthPaise ?? 0;

  return (
    <div className="space-y-6">
      <PageHeader
        title="Dashboard"
        subtitle="Collections, dues, expenses and what needs you today."
        actions={canWriteAccounts(role) ? (
          <Link to="/admin/billing/generate" className="inline-flex items-center gap-2 h-11 px-4 rounded-[var(--radius-button)] bg-[var(--color-forest)] text-white text-sm font-semibold shadow-[0_4px_12px_rgb(20_56_44/0.22)] hover:bg-[var(--color-ink)]">
            <FilePlus2 size={17} /> Generate bills
          </Link>
        ) : undefined}
      />

      {noPaymentDetails && (
        <div className="bg-[var(--color-warning-soft)] border border-[var(--color-warning)] text-[#6B5A1E] rounded-[var(--radius-card)] p-4 flex flex-wrap items-center justify-between gap-3" role="status">
          <span>Residents cannot pay yet: your society has no UPI ID or bank account saved.</span>
          {canEditPaymentDetails(role) ? (
            <Link to="/admin/settings" className="font-semibold underline">Add payment details</Link>
          ) : (
            <span className="text-sm">Ask an admin to add one in Settings.</span>
          )}
        </div>
      )}

      <Entrance>
        <section aria-label={`${month} collections`} className="lw-dark grid items-center gap-7 rounded-[18px] bg-[var(--lw-night)] p-5 text-white sm:p-7 lg:grid-cols-2 lg:gap-10">
          <div>
            <p className="text-[15px] text-[#C4D3CB]">Collected for {month}</p>
            <p className="mt-1 text-[44px] sm:text-[56px] font-bold leading-none tracking-[-0.03em] tnum"><CountUp value={collected} format={(n) => compactRupees(n)} /></p>
            <p className="mt-2 text-[15px] text-[#C4D3CB]">{billed > 0 ? `${pct}% of ${compactRupees(billed)} billed` : 'No bills for this month yet'}</p>
            <div className="mt-4"><AnimatedBar value={billed > 0 ? collected / billed : 0} height={8} color="var(--lw-lit)" track="var(--lw-wall)" /></div>
            {lights && lights.length > 0 && (
              <p className="mt-5 text-[19px] font-semibold">{flatsIn('PAID')} of {lights.length.toLocaleString('en-IN')} flats paid, {flatsIn('BEHIND')} behind</p>
            )}
            <Link to="/admin/accounting/reports" className="mt-3 inline-flex items-center gap-1 text-[14px] font-semibold text-[var(--lw-lit)] hover:underline">
              Open collection report <ChevronRight size={15} />
            </Link>
          </div>
          {lights && lights.length > 0
            ? <FlatBuilding flats={lights} />
            : lights && <p className="rounded-[10px] bg-[var(--lw-wall)] p-6 text-[15px] text-[#D3E0D9]">Add your flats and each one appears here as a window that lights up when it has paid.</p>}
        </section>
      </Entrance>

      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatTile i={1} label="Overdue" tone="red" value={<CountUp value={data.totalOverdueAmount ?? 0} format={(n) => compactRupees(n)} />} caption={`${data.flatsBehind ?? 0} flats behind`} to="/admin/billing/manage" />
        <StatTile i={2} label="Open complaints" value={<CountUp value={data.openComplaints ?? 0} />} caption={`${data.unassignedComplaints ?? 0} unassigned`} to="/admin/helpdesk" />
        <StatTile i={3} label="Total residents" value={<CountUp value={data.activeResidents ?? 0} />} caption={`${data.totalFlats ?? 0} flats`} to={canManageCommunity(role) ? '/admin/flats' : undefined} />
        <StatTile
          i={4}
          label={`Expenses · ${new Date().toLocaleDateString('en-IN', { month: 'short' })}`}
          value={<CountUp value={thisMonth} format={(n) => compactRupees(n)} />}
          caption={`Last month ${compactRupees(lastMonth)}`}
          to="/admin/accounting/expenses"
        />
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <Surface i={5} className="h-full">
          <SectionHeader title="Pending actions" trailing={pending.length ? `${pending.length}` : undefined} />
          {pending.length === 0 ? (
            <p className="py-8 text-center text-sm text-[var(--color-text-muted)]">Nothing waiting. You're up to date.</p>
          ) : (
            <div className="divide-y divide-[var(--color-border)]">
              {pending.map((p) => <ActionRow key={p.title} icon={p.icon} tone={p.tone} title={p.title} sub={p.sub} to={p.to} />)}
            </div>
          )}
        </Surface>
        <Surface i={6} className="h-full">
          <SectionHeader title="Collection trend" trailing="6 months" />
          {(data.collectionTrend?.length ?? 0) > 0 ? <TrendBars points={data.collectionTrend!} /> : <p className="py-10 text-center text-sm text-[var(--color-text-muted)]">No data yet</p>}
        </Surface>
      </div>

      <div className="grid gap-4 lg:grid-cols-2">
        <Surface i={7} className="h-full">
          <SectionHeader title="Outstanding by ageing" trailing={compactRupees(data.totalOverdueAmount ?? 0)} />
          {data.ageing ? <AgeingDonut ageing={data.ageing} /> : <p className="py-10 text-center text-sm text-[var(--color-text-muted)]">No data yet</p>}
        </Surface>
        <Surface i={8} className="h-full">
          <div className="flex items-center justify-between gap-3 mb-3">
            <h2 className="text-[16px] font-bold">Expenses this month</h2>
            {over && (
              <span className="inline-flex items-center gap-1 h-6 px-2.5 rounded-full bg-[var(--color-warning-soft)] text-[#8A6D1E] text-xs font-medium">
                <AlertTriangle size={12} /> {over.name} over budget
              </span>
            )}
          </div>
          {spent.length === 0 ? (
            <p className="py-8 text-center text-sm text-[var(--color-text-muted)]">Nothing spent yet this month.</p>
          ) : (
            <ul className="space-y-3.5">
              {spent.slice(0, 6).map((c, i) => (
                <li key={c.id}>
                  <div className="flex justify-between text-[14px] mb-1.5">
                    <span>{c.name}</span>
                    <span className={`font-semibold tnum ${c.overBudget ? 'text-[var(--color-danger)]' : ''}`}>{wholeRupees(c.spentThisMonthPaise ?? 0)}</span>
                  </div>
                  <AnimatedBar value={(c.spentThisMonthPaise ?? 0) / maxSpent} height={6} i={i} color={c.overBudget ? 'var(--color-danger)' : 'var(--color-forest)'} />
                </li>
              ))}
            </ul>
          )}
        </Surface>
      </div>

      <section>
        <SectionHeader title="Quick actions" />
        <Entrance i={9} className="grid grid-cols-3 sm:grid-cols-6 gap-3">
          {canWriteAccounts(role) && <QuickAction icon={FilePlus2} label="Generate bills" to="/admin/billing/generate" />}
          {canManageCommunity(role) && <QuickAction icon={Megaphone} label="Post notice" to="/admin/community" tone="blue" />}
          {canManageCommunity(role) && <QuickAction icon={CalendarPlus} label="Schedule meeting" to="/admin/community" tone="dark" />}
          <QuickAction icon={Receipt} label="Record expense" to="/admin/accounting/expenses" tone="amber" />
          {canWriteAccounts(role) && <QuickAction icon={Wallet} label="Record payment" to="/admin/accounting/payments/record" />}
          {canManageCommunity(role) && <QuickAction icon={CreditCard} label="Manage residents" to="/admin/flats" tone="blue" />}
        </Entrance>
      </section>
    </div>
  );
};
