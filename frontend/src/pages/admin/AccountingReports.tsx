import React, { useMemo, useState } from 'react';
import { PageHeader } from '../../components/ui/Design';
import { Button } from '../../components/ui/Button';
import { Alert, Empty, Field, Loading, Panel, Table, Tabs, Td, Th } from '../../components/ui/Kit';
import { inputCls } from '../../components/ui/styles';
import { FlatsNotice } from '../../components/FlatsNotice';
import { useFlatOptions } from '../../hooks/useFlatOptions';
import { useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import type { LedgerEntry } from '../../services/dues';
import { rupees } from '../../services/dues';
import { apiMessage } from '../../services/errors';
import { downloadFile } from '../../services/files';
import { addMonths, currentMonth } from '../../services/billingMonths';
import { todayInIndia } from '../../services/utrPayment';

/** FT4 reports with filters and XLSX/PDF downloads, the flat ledger and the trial balance. */

type Tab = 'collections' | 'defaulters' | 'pnl' | 'balance' | 'expenses' | 'trial' | 'flat';
const tabs = [
  ['collections', 'Collections'],
  ['defaulters', 'Defaulters'],
  ['pnl', 'Income & expenditure'],
  ['balance', 'Balance sheet'],
  ['expenses', 'Expenses'],
  ['trial', 'Trial balance'],
  ['flat', 'Flat ledger'],
] as const;

const base = '/admin/accounting';

const accountLabel = (k: string) => k === 'WRITE_OFF' ? 'Dues written off' : k.replace(/_/g, ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase());

const Downloads: React.FC<{ path: string; name: string; params?: Record<string, string | undefined>; onError: (m: string) => void; xlsxPath?: string }> = ({
  path,
  name,
  params,
  onError,
  xlsxPath,
}) => {
  const [busy, setBusy] = useState<'' | 'xlsx' | 'pdf'>('');
  const get = async (kind: 'xlsx' | 'pdf') => {
    setBusy(kind);
    try {
      await downloadFile(kind === 'xlsx' ? (xlsxPath ?? `${path}/export`) : `${path}/pdf`, `${name}.${kind}`, params);
    } catch (e) {
      onError(apiMessage(e, 'Could not download the file.'));
    } finally {
      setBusy('');
    }
  };
  return (
    <div className="flex gap-2">
      <Button size="sm" variant="secondary" isLoading={busy === 'xlsx'} onClick={() => get('xlsx')}>Download XLSX</Button>
      {!xlsxPath && <Button size="sm" variant="secondary" isLoading={busy === 'pdf'} onClick={() => get('pdf')}>Download PDF</Button>}
    </div>
  );
};

const BreakdownTable: React.FC<{ rows: Record<string, number>; total: number; totalLabel: string }> = ({ rows, total, totalLabel }) => (
  <Table head={<><Th>Account</Th><Th right>Amount</Th></>}>
    {Object.entries(rows).map(([k, v]) => (
      <tr key={k}><Td>{accountLabel(k)}</Td><Td right>{rupees(v)}</Td></tr>
    ))}
    <tr className="font-semibold"><Td>{totalLabel}</Td><Td right>{rupees(total)}</Td></tr>
  </Table>
);

export const AccountingReports: React.FC = () => {
  const [tab, setTab] = useState<Tab>('collections');
  const [error, setError] = useState('');
  const [block, setBlock] = useState('');
  const [flatId, setFlatId] = useState('');
  const [from, setFrom] = useState(`${addMonths(currentMonth(), -2)}-01`);
  const [to, setTo] = useState(todayInIndia());
  const [categoryId, setCategoryId] = useState('');

  const options = useFlatOptions();
  const { flats } = options;
  const categories = useLoad(async () => (await api.get<{ id: string; name: string }[]>(`${base}/expenses/categories`)).data);
  const blocks = useMemo(() => [...new Set(flats.map((f) => f.block).filter(Boolean))].sort(), [flats]);

  const flatFilter = { block: block || undefined, flatId: flatId || undefined };
  const range = { from, to };

  const report = useLoad(async () => {
    setError('');
    switch (tab) {
      case 'collections':
        return (await api.get(`${base}/reports/collections`, { params: flatFilter })).data;
      case 'defaulters':
        return (await api.get(`${base}/reports/defaulters`, { params: flatFilter })).data;
      case 'pnl':
        return (await api.get(`${base}/reports/pnl`, { params: range })).data;
      case 'balance':
        return (await api.get(`${base}/reports/balance-sheet`)).data;
      case 'expenses':
        return (await api.get(`${base}/reports/expenses`, { params: { ...range, categoryId: categoryId || undefined } })).data;
      case 'trial':
        return (await api.get(`${base}/ledger/trial-balance`)).data;
      case 'flat':
        return flatId ? (await api.get<LedgerEntry[]>(`${base}/ledger/flat/${flatId}`)).data : null;
    }
  }, [tab, block, flatId, from, to, categoryId]);

  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const d = report.data as any;

  const flatFilters = (
    <div className="grid gap-3 sm:grid-cols-3">
      <Field label="Block">
        <select className={inputCls} value={block} onChange={(e) => setBlock(e.target.value)}>
          <option value="">All blocks</option>
          {blocks.map((b) => <option key={b} value={b}>{b}</option>)}
        </select>
      </Field>
      <Field label="Flat">
        <select className={inputCls} value={flatId} onChange={(e) => setFlatId(e.target.value)}>
          <option value="">All flats</option>
          {flats.map((f) => <option key={f.id} value={f.id}>{f.code}</option>)}
        </select>
      </Field>
    </div>
  );
  const rangeFilters = (extra?: React.ReactNode) => (
    <div className="grid gap-3 sm:grid-cols-3">
      <Field label="From"><input type="date" className={inputCls} value={from} max={to} onChange={(e) => setFrom(e.target.value)} /></Field>
      <Field label="To"><input type="date" className={inputCls} value={to} min={from} onChange={(e) => setTo(e.target.value)} /></Field>
      {extra}
    </div>
  );

  const body = () => {
    if (report.loading) return <Loading />;
    if (report.error) return <Alert>{report.error}</Alert>;
    switch (tab) {
      case 'collections':
        return (
          <>
            <FlatsNotice options={options} />
            {flatFilters}
            <Downloads path={`${base}/reports/collections`} name="collections" params={flatFilter} onError={setError} />
            {!d?.length ? <Empty>No collections yet.</Empty> : (
              <Table head={<><Th>Flat</Th><Th right>Collected</Th><Th right>Paid from credit</Th><Th right>Payments</Th><Th>Last payment</Th></>}>
                {d.map((r: { flatId: string; flatCode: string; totalCollectedPaise: number; paidFromCreditPaise: number; paymentsCount: number; lastPaymentDate?: string }) => (
                  <tr key={r.flatId}><Td>{r.flatCode}</Td><Td right>{rupees(r.totalCollectedPaise)}</Td><Td right>{rupees(r.paidFromCreditPaise)}</Td><Td right>{r.paymentsCount}</Td><Td>{r.lastPaymentDate ?? '-'}</Td></tr>
                ))}
              </Table>
            )}
          </>
        );
      case 'defaulters':
        return (
          <>
            <FlatsNotice options={options} />
            {flatFilters}
            <Downloads path={`${base}/reports/defaulters`} name="defaulters" params={flatFilter} onError={setError} />
            {!d?.length ? <Empty>No flat has unpaid bills.</Empty> : (
              <Table head={<><Th>Flat</Th><Th right>Total due</Th><Th right>Unpaid bills</Th></>}>
                {d.map((r: { flatId: string; flatCode: string; totalDuePaise: number; unpaidBillsCount: number }) => (
                  <tr key={r.flatId}><Td>{r.flatCode}</Td><Td right className="text-red-700 font-medium">{rupees(r.totalDuePaise)}</Td><Td right>{r.unpaidBillsCount}</Td></tr>
                ))}
              </Table>
            )}
          </>
        );
      case 'pnl':
        return (
          <>
            {rangeFilters()}
            <Downloads path={`${base}/reports/pnl`} name="income_and_expenditure" params={range} onError={setError} />
            {d && (
              <div className="grid gap-6 md:grid-cols-2">
                <div><h3 className="font-semibold mb-2">Income</h3><BreakdownTable rows={d.incomeBreakdownPaise ?? {}} total={d.totalIncomePaise} totalLabel="Total income" /></div>
                <div><h3 className="font-semibold mb-2">Expenditure</h3><BreakdownTable rows={d.expenseBreakdownPaise ?? {}} total={d.totalExpensePaise} totalLabel="Total expenditure" /></div>
                <p className={`md:col-span-2 text-lg font-semibold ${d.netSurplusPaise < 0 ? 'text-red-700' : 'text-green-700'}`}>
                  {d.netSurplusPaise < 0 ? 'Deficit' : 'Surplus'}: {rupees(Math.abs(d.netSurplusPaise))}
                </p>
                {d.basis && <p className="md:col-span-2 text-sm text-[var(--color-neutral-600)]">{d.basis}</p>}
              </div>
            )}
          </>
        );
      case 'balance':
        return (
          <>
            <Downloads path={`${base}/reports/balance-sheet`} name="balance_sheet" onError={setError} />
            {d && (
              <>
                {!(d.balanced ?? d.isBalanced) && <Alert kind="warning">The balance sheet does not balance. Check the trial balance.</Alert>}
                <div className="grid gap-6 md:grid-cols-2">
                  <div><h3 className="font-semibold mb-2">Assets</h3><BreakdownTable rows={d.assetsPaise ?? {}} total={d.totalAssetsPaise} totalLabel="Total assets" /></div>
                  <div><h3 className="font-semibold mb-2">Liabilities and equity</h3><BreakdownTable rows={d.liabilitiesAndEquityPaise ?? {}} total={d.totalLiabilitiesAndEquityPaise} totalLabel="Total" /></div>
                </div>
              </>
            )}
          </>
        );
      case 'expenses':
        return (
          <>
            {rangeFilters(
              <Field label="Category">
                <select className={inputCls} value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
                  <option value="">All categories</option>
                  {(categories.data ?? []).map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                </select>
              </Field>,
            )}
            {categories.error && <Alert>{categories.error}</Alert>}
            <Downloads path={`${base}/reports/expenses`} name="expenses" params={{ ...range, categoryId: categoryId || undefined }} onError={setError} />
            {d && (d.categories?.length ? (
              <div className="space-y-6">
                <p className="font-semibold">{d.expenseCount} expenses, {rupees(d.totalPaise)}</p>
                {d.categories.map((c: { categoryId: string; categoryName: string; totalPaise: number; items: { id: string; expenseDate: string; vendor?: string; description?: string; amountPaise: number }[] }) => (
                  <div key={c.categoryId}>
                    <h3 className="font-semibold mb-2">{c.categoryName}: {rupees(c.totalPaise)}</h3>
                    <Table head={<><Th>Date</Th><Th>Vendor</Th><Th>Description</Th><Th right>Amount</Th></>}>
                      {c.items.map((i) => (
                        <tr key={i.id}><Td>{i.expenseDate}</Td><Td>{i.vendor ?? '-'}</Td><Td>{i.description ?? '-'}</Td><Td right>{rupees(i.amountPaise)}</Td></tr>
                      ))}
                    </Table>
                  </div>
                ))}
              </div>
            ) : <Empty>No expenses in this period.</Empty>)}
          </>
        );
      case 'trial':
        return (
          <>
            <Downloads path={`${base}/ledger`} xlsxPath={`${base}/ledger/export`} name="ledger" onError={setError} />
            {d && (
              <>
                {d.totalDebits !== d.totalCredits && <Alert kind="warning">Debits and credits do not match.</Alert>}
                <Table head={<><Th>Account</Th><Th right>Balance</Th></>}>
                  {Object.entries((d.accountBalancesPaise ?? {}) as Record<string, number>).map(([k, v]) => (
                    <tr key={k}><Td>{accountLabel(k)}</Td><Td right>{rupees(v)}</Td></tr>
                  ))}
                  <tr className="font-semibold"><Td>Total debits / credits</Td><Td right>{rupees(d.totalDebits)} / {rupees(d.totalCredits)}</Td></tr>
                </Table>
              </>
            )}
          </>
        );
      case 'flat':
        return (
          <>
            <FlatsNotice options={options} />
            <div className="grid gap-3 sm:grid-cols-3">
              <Field label="Flat">
                <select className={inputCls} value={flatId} onChange={(e) => setFlatId(e.target.value)}>
                  <option value="">Choose a flat</option>
                  {flats.map((f) => <option key={f.id} value={f.id}>{f.code}</option>)}
                </select>
              </Field>
            </div>
            {!flatId ? <Empty>Choose a flat to see its ledger.</Empty> : !d?.length ? <Empty>No entries for this flat.</Empty> : (
              <Table head={<><Th>Date</Th><Th>Description</Th><Th right>Charged</Th><Th right>Paid</Th><Th right>Balance</Th></>}>
                {(d as LedgerEntry[]).map((e, i) => (
                  <tr key={i}>
                    <Td>{new Date(e.date).toLocaleDateString('en-IN')}</Td><Td>{e.description}</Td>
                    <Td right>{e.debitPaise ? rupees(e.debitPaise) : ''}</Td><Td right>{e.creditPaise ? rupees(e.creditPaise) : ''}</Td>
                    <Td right className="font-medium">{rupees(e.runningBalancePaise)}</Td>
                  </tr>
                ))}
              </Table>
            )}
          </>
        );
    }
  };

  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Accounts · Admin" title="Reports" subtitle="Financial and operational reports. Apt code on every resident line." />
    <Panel title="Report">
      <Tabs value={tab} onChange={(t) => { setTab(t); setError(''); }} tabs={tabs} />
      {error && <Alert>{error}</Alert>}
      {body()}
    </Panel>
    </div>
  );
};
