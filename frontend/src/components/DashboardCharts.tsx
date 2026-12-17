import React from 'react';
import {
  Bar, BarChart, CartesianGrid, Legend, Line, LineChart, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from 'recharts';
import {
  collectionRows, compactRupees, expenseRows, hasData, type CollectionPoint, type ExpensePoint,
} from '../services/dashboardCharts';
import { rupees } from '../services/dues';

const MUTED = 'var(--color-neutral-500)';
const tick = { fill: MUTED };
const margin = { top: 16, right: 16, left: 8, bottom: 5 };
const tooltip = { borderRadius: '8px', border: '1px solid var(--color-neutral-200)' };
const exact = (value: unknown) => rupees(Number(value));
/** Legend words stay in text ink; the coloured mark beside them says which series it is. */
const legendText = (value: string) => <span className="text-[var(--color-neutral-600)]">{value}</span>;

const Card: React.FC<{ title: string; note?: string; empty: boolean; head: string[]; rows: (string | number)[][]; children: React.ReactElement }> = ({
  title, note, empty, head, rows, children,
}) => (
  <div className="bg-white p-6 rounded-xl shadow-sm border border-[var(--color-neutral-200)]">
    <h3 className="text-lg font-bold text-[var(--color-neutral-900)]">{title}</h3>
    <p className="min-h-5 mb-4 text-sm text-[var(--color-neutral-500)]">{!empty && note}</p>
    {empty ? (
      <p className="h-72 flex items-center justify-center text-[var(--color-neutral-500)]">No data yet</p>
    ) : (
      <>
        <div className="h-72">
          <ResponsiveContainer width="100%" height="100%">{children}</ResponsiveContainer>
        </div>
        <details className="mt-3 text-sm text-[var(--color-neutral-600)]">
          <summary className="cursor-pointer">Show as a table</summary>
          <table className="w-full mt-2">
            <thead>
              <tr>{head.map((h, i) => <th key={h} scope="col" className={`py-1 font-medium ${i ? 'text-right' : 'text-left'}`}>{h}</th>)}</tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row[0]} className="border-t border-[var(--color-neutral-200)]">
                  {row.map((cell, i) => <td key={head[i]} className={`py-1 ${i ? 'text-right' : ''}`}>{typeof cell === 'number' ? rupees(cell) : cell}</td>)}
                </tr>
              ))}
            </tbody>
          </table>
        </details>
      </>
    )}
  </div>
);

/** V5: what was billed for each month against how much of it has been paid. */
export const CollectionsChart: React.FC<{ points?: CollectionPoint[] }> = ({ points }) => {
  const rows = collectionRows(points);
  return (
    <Card title="Collections, last 6 months" empty={!hasData(rows)} head={['Month', 'Expected', 'Collected']}
      rows={rows.map((r) => [r.name, r.expected, r.collected])}>
      <BarChart data={rows} margin={margin} barGap={2}>
        <CartesianGrid vertical={false} stroke="var(--color-neutral-200)" />
        <XAxis dataKey="name" axisLine={false} tickLine={false} tick={tick} />
        <YAxis axisLine={false} tickLine={false} tick={tick} tickFormatter={compactRupees} />
        <Tooltip cursor={{ fill: 'var(--color-neutral-100)' }} itemSorter={() => 0} formatter={exact} contentStyle={tooltip} itemStyle={{ color: 'var(--color-neutral-900)' }} />
        <Legend formatter={legendText} itemSorter={null} />
        <Bar dataKey="expected" name="Expected" fill="var(--color-neutral-400)" radius={[4, 4, 0, 0]} maxBarSize={24} isAnimationActive={false} />
        <Bar dataKey="collected" name="Collected" fill="var(--color-primary-600)" radius={[4, 4, 0, 0]} maxBarSize={24} isAnimationActive={false} />
      </BarChart>
    </Card>
  );
};

/** V5: spending per month, with the monthly budget when the society has set one. */
export const ExpensesChart: React.FC<{ points?: ExpensePoint[]; budgetPaise?: number | null }> = ({ points, budgetPaise }) => {
  const rows = expenseRows(points);
  return (
    <Card title="Expenses, last 6 months" note={budgetPaise != null ? `Dashed line: monthly budget ${rupees(budgetPaise)}` : undefined}
      empty={!hasData(rows)} head={['Month', 'Spent']} rows={rows.map((r) => [r.name, r.amount])}>
      <LineChart data={rows} margin={margin}>
        <CartesianGrid vertical={false} stroke="var(--color-neutral-200)" />
        <XAxis dataKey="name" axisLine={false} tickLine={false} tick={tick} padding={{ left: 16, right: 16 }} />
        <YAxis axisLine={false} tickLine={false} tick={tick} tickFormatter={compactRupees} />
        <Tooltip formatter={exact} contentStyle={tooltip} itemStyle={{ color: 'var(--color-neutral-900)' }} />
        {budgetPaise != null && (
          <ReferenceLine y={budgetPaise} stroke={MUTED} strokeDasharray="4 4" ifOverflow="extendDomain" />
        )}
        <Line type="linear" dataKey="amount" name="Spent" stroke="var(--color-primary-600)" strokeWidth={2} dot={{ r: 4 }} activeDot={{ r: 6 }} isAnimationActive={false} />
      </LineChart>
    </Card>
  );
};
