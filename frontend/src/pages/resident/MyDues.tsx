import React, { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { PaySeveralBills } from '../../components/PaySeveralBills';
import { Button } from '../../components/ui/Button';
import { Alert, Empty, Pill, Table, Td, Th } from '../../components/ui/Kit';
import { Chips, HeroCard, PageHeader, Segmented, Surface, FootNote } from '../../components/ui/Design';
import { CountUp } from '../../components/ui/motion';
import { methodLabel, wholeRupees } from '../../services/format';
import { useMe } from '../../hooks/useMe';
import { committeeConfirmed, dues, monthLabel, rupees, saveBlob, type Bill, type LedgerEntry, type Payment } from '../../services/dues';
import { apiMessage } from '../../services/errors';
import { billsToPay, billSubmission, isPayable, outstandingPaise } from '../../services/utrPayment';

type Tab = 'bills' | 'payments' | 'statement';

const statusTone = (status: string): 'green' | 'yellow' | 'red' | 'grey' =>
  status === 'PAID' || status === 'CONFIRMED' || status === 'CREDITED'
    ? 'green'
    : status === 'PENDING' || status === 'PARTIALLY_PAID' || status === 'SUBMITTED'
      ? 'yellow'
      : status === 'VOID' || status === 'CANCELLED' || status === 'WRITTEN_OFF'
        ? 'grey'
        : 'red';

const statusLabel = (status: string) =>
  status === 'SUBMITTED' ? 'Waiting for confirmation'
    : status === 'FAILED' ? 'Rejected'
      : status === 'CREDITED' ? 'Kept as credit' // L2: the bill was paid meanwhile; this part went to the flat's credit
        : (status.charAt(0) + status.slice(1).toLowerCase()).replace(/_/g, ' ');

export const StatusPill: React.FC<{ status: string }> = ({ status }) => <Pill tone={statusTone(status)}>{statusLabel(status)}</Pill>;

type BillFilter = 'ALL' | 'PAID' | 'PENDING' | 'OVERDUE';
const FILTERS: ReadonlyArray<readonly [BillFilter, string]> = [['ALL', 'All'], ['PAID', 'Paid'], ['PENDING', 'Pending'], ['OVERDUE', 'Overdue']];
const matches = (b: Bill, f: BillFilter) =>
  f === 'ALL' ? true : f === 'PAID' ? b.status === 'PAID' : f === 'OVERDUE' ? b.status === 'OVERDUE' : b.status === 'PENDING' || b.status === 'PARTIALLY_PAID';

const fmtDate = (iso?: string | null) => (iso ? new Date(iso).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '-');

export const MyDues: React.FC = () => {
  const [tab, setTab] = useState<Tab>('bills');
  const [bills, setBills] = useState<Bill[]>([]);
  const [payments, setPayments] = useState<Payment[] | null>(null);
  const [ledger, setLedger] = useState<LedgerEntry[] | null>(null);
  const [credit, setCredit] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState<string | null>(null);
  const [payingSeveral, setPayingSeveral] = useState(false);
  const [justSubmitted, setJustSubmitted] = useState(false);
  const [filter, setFilter] = useState<BillFilter>('ALL');
  const me = useMe();

  const load = useCallback(async () => {
    setError('');
    try {
      const [b, c, p] = await Promise.all([dues.bills(), dues.advancePaise().catch(() => 0), dues.payments()]);
      setBills(b);
      setPayments(p);
      setCredit(c);
    } catch (e) {
      setError(apiMessage(e, 'Could not load your bills.'));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    if (tab === 'statement' && ledger === null) {
      dues.ledger().then(setLedger).catch((e) => setError(apiMessage(e, 'Could not load your statement.')));
    }
  }, [tab, ledger]);

  const download = async (key: string, fetchPdf: () => Promise<Blob>, fileName: string) => {
    setBusy(key);
    setError('');
    try {
      saveBlob(await fetchPdf(), fileName);
    } catch (e) {
      setError(apiMessage(e, 'Could not download the PDF.'));
    } finally {
      setBusy(null);
    }
  };

  const toPay = billsToPay(bills, payments ?? []);

  const submittedSeveral = async () => {
    setPayingSeveral(false);
    setJustSubmitted(true);
    await load();
  };

  const totalDue = bills.filter(isPayable).reduce((sum, b) => sum + outstandingPaise(b), 0);

  const aptCode = me?.aptCode;
  const shown = bills.filter((b) => matches(b, filter));

  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Dues · Resident" title="My dues" subtitle="Every bill for your flat, with its late fees and status." />

      {error && <Alert>{error}</Alert>}

      <div className="grid gap-4 lg:grid-cols-[1.5fr_1fr]">
        <HeroCard
          eyebrow={`Outstanding${aptCode ? ` · ${aptCode}` : ''}`}
          amount={<CountUp value={totalDue} format={(n) => wholeRupees(n)} />}
          sub={totalDue > 0 ? 'Open a bill to pay it, or pay several at once.' : "You're all paid up."}
          i={1}
        >
          <div className="mt-4 flex flex-wrap items-center gap-4">
            {toPay.length > 1 ? (
              <button
                type="button"
                onClick={() => { setTab('bills'); setJustSubmitted(false); setPayingSeveral(true); }}
                className="h-11 px-5 rounded-[var(--radius-button)] bg-white text-[var(--color-forest)] text-[15px] font-semibold hover:bg-white/90"
              >
                Pay all due
              </button>
            ) : toPay.length === 1 ? (
              <Link to={`/resident/dues/${toPay[0].id}`} className="inline-flex items-center h-11 px-5 rounded-[var(--radius-button)] bg-white text-[var(--color-forest)] text-[15px] font-semibold hover:bg-white/90">
                Pay now
              </Link>
            ) : null}
            <button type="button" onClick={() => setTab('statement')} className="text-[14px] font-semibold text-[var(--color-warning)] hover:underline">
              Ledger →
            </button>
          </div>
        </HeroCard>
        <Surface i={2} className="h-full flex flex-col justify-center">
          <p className="text-[13px] text-[var(--color-text-muted)]">Credit with the society</p>
          <p className="mt-1 text-[28px] font-bold text-[var(--color-action)]"><CountUp value={credit} format={(n) => wholeRupees(n)} /></p>
          <p className="mt-1 text-xs text-[var(--color-text-muted)]">Used automatically on your next bills.</p>
        </Surface>
      </div>

      <Segmented
        value={tab}
        onChange={setTab}
        options={[['bills', 'Bills'], ['payments', 'Payments'], ['statement', 'Statement']]}
        className="w-full sm:w-fit sm:min-w-[380px]"
      />

      {tab === 'bills' && justSubmitted && <Alert kind="success">Submitted. Your committee will confirm it.</Alert>}
      {tab === 'bills' && payingSeveral && (
        <PaySeveralBills bills={toPay} onSubmitted={submittedSeveral} onCancel={() => setPayingSeveral(false)} />
      )}

      {tab === 'bills' && (
        <>
          {aptCode && <p className="text-[13px] text-[var(--color-text-muted)]">Bills for {aptCode}{me?.flatLabel ? ` · Flat ${me.flatLabel}` : ''}</p>}
          <Chips value={filter} onChange={setFilter} options={FILTERS} />
          <Surface padded={false} i={3}>
            {loading ? (
              <Empty>Loading bills...</Empty>
            ) : shown.length === 0 ? (
              <Empty>{bills.length === 0 ? 'No bills yet.' : 'No bills match this filter.'}</Empty>
            ) : (
              <div className="px-4">
                <Table head={<><Th>Month</Th><Th right>Bill</Th><Th right>Late fee</Th><Th right>Total</Th><Th>Status</Th><Th>Due</Th><Th /></>}>
                  {shown.map((bill) => {
                    const submission = isPayable(bill) ? billSubmission(bill.id, payments ?? []) : null;
                    const late = (bill.lateFeePaise ?? 0) > 0;
                    return (
                      <tr key={bill.id} className="hover:bg-[var(--color-page)]/60 transition-colors">
                        <Td className="font-semibold whitespace-nowrap">{monthLabel(bill.billingMonth)}</Td>
                        <Td right className="tnum">{wholeRupees(bill.baseAmountPaise)}</Td>
                        <Td right className={`tnum ${late ? 'text-[var(--color-danger)]' : 'text-[var(--color-text-hint)]'}`}>{late ? wholeRupees(bill.lateFeePaise ?? 0) : '–'}</Td>
                        <Td right className={`tnum font-semibold ${late ? 'text-[var(--color-danger)]' : ''}`}>{wholeRupees(bill.totalPaise)}</Td>
                        <Td>
                          <StatusPill status={bill.status} />
                          {isPayable(bill) && outstandingPaise(bill) !== bill.totalPaise && (
                            <p className="text-xs text-[var(--color-text-muted)] mt-1">{rupees(outstandingPaise(bill))} left</p>
                          )}
                          {submission?.kind === 'submitted' && <p className="text-xs text-[#6B5A1E] mt-1">Payment submitted</p>}
                          {submission?.kind === 'rejected' && <p className="text-xs text-[var(--color-danger)] mt-1">Rejected: {submission.note}</p>}
                        </Td>
                        <Td className="text-[var(--color-text-muted)] whitespace-nowrap">{fmtDate(bill.dueDate)}</Td>
                        <Td right>
                          <Link to={`/resident/dues/${bill.id}`} className="font-semibold text-[var(--color-action)] hover:underline whitespace-nowrap">
                            {submission?.kind === 'rejected' ? 'Submit again' : submission?.kind === 'submitted' || !isPayable(bill) ? 'View' : 'View and pay'}
                          </Link>
                        </Td>
                      </tr>
                    );
                  })}
                </Table>
              </div>
            )}
          </Surface>
          <FootNote>Payments go straight to your society. A bill shows as paid once your committee has checked the UTR and confirmed it.</FootNote>
        </>
      )}

      {tab === 'payments' && (
        <Surface padded={false} i={1}>
          {payments === null ? (
            <Empty>Loading payments...</Empty>
          ) : payments.length === 0 ? (
            <Empty>No payments yet.</Empty>
          ) : (
            <div className="px-4">
              <Table head={<><Th>Date</Th><Th right>Amount</Th><Th>Method</Th><Th>Reference</Th><Th>Status</Th><Th /></>}>
                {payments.map((p) => (
                  <tr key={p.id}>
                    <Td className="whitespace-nowrap">{fmtDate(p.paymentDate)}</Td>
                    <Td right className="font-semibold tnum">{rupees(p.amountPaise)}</Td>
                    <Td className="text-[var(--color-text-muted)]">{methodLabel(p.paymentMethod) || '-'}</Td>
                    <Td mono className="text-[var(--color-text-muted)]">{p.referenceId ?? '-'}</Td>
                    <Td>
                      <StatusPill status={p.status} />
                      {p.status === 'FAILED' && p.reviewNote && <p className="text-xs text-[var(--color-danger)] mt-1">Rejected: {p.reviewNote}</p>}
                      {committeeConfirmed(p) && <p className="text-xs text-[var(--color-text-muted)] mt-1">{committeeConfirmed(p)}</p>}
                    </Td>
                    <Td right>
                      {p.status === 'CONFIRMED' && (
                        <Button size="sm" variant="secondary" isLoading={busy === p.id} onClick={() => download(p.id, () => dues.receiptPdf(p.id), `receipt-${p.id}.pdf`)}>
                          Receipt PDF
                        </Button>
                      )}
                    </Td>
                  </tr>
                ))}
              </Table>
            </div>
          )}
        </Surface>
      )}

      {tab === 'statement' && (
        <Surface padded={false} i={1}>
          <div className="flex items-center justify-between gap-3 px-4 pt-4">
            <h2 className="text-[16px] font-bold">Statement</h2>
            <Button size="sm" variant="secondary" isLoading={busy === 'ledger'} onClick={() => download('ledger', dues.ledgerPdf, 'statement.pdf')}>
              Download statement PDF
            </Button>
          </div>
          {ledger === null ? (
            <Empty>Loading statement...</Empty>
          ) : ledger.length === 0 ? (
            <Empty>No entries yet.</Empty>
          ) : (
            <div className="px-4">
              <Table head={<><Th>Date</Th><Th>Description</Th><Th right>Charged</Th><Th right>Paid</Th><Th right>Balance</Th></>}>
                {ledger.map((e, i) => (
                  <tr key={i}>
                    <Td className="whitespace-nowrap">{fmtDate(e.date)}</Td>
                    <Td>{e.description}</Td>
                    <Td right className="tnum">{e.debitPaise ? rupees(e.debitPaise) : ''}</Td>
                    <Td right className="tnum text-[var(--color-action)]">{e.creditPaise ? rupees(e.creditPaise) : ''}</Td>
                    <Td right className="tnum font-semibold">{rupees(e.runningBalancePaise)}</Td>
                  </tr>
                ))}
              </Table>
            </div>
          )}
        </Surface>
      )}
    </div>
  );
};
