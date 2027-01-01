import React, { useEffect } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { DemoRequestForm } from '../components/DemoRequestForm';
import { LitBuilding } from '../components/LitBuilding';
import { LogoMark } from '../components/LogoMark';

/** The sales page ("Lit windows"): every flat is a window, and its light comes on when it has paid. */

const wrap = 'mx-auto w-full max-w-[1240px] px-5 sm:px-8 lg:px-12';
const h2 = 'text-[34px] sm:text-[44px] lg:text-[52px] font-bold leading-[1.05] tracking-[-0.03em] text-balance';

// One flat's payment, step by step. Sample data.
const steps = [
  { title: 'The bill goes out', body: "Generate every flat's monthly bill in one go. Late fees follow the rule your society sets.", code: 'B-402', detail: 'December maintenance', status: 'Due 10 Dec' },
  { title: 'The resident pays you', body: "Money goes straight to the society's own UPI ID or bank account. It never passes through us.", code: 'To', detail: 'Your society', status: 'Paid by UPI' },
  { title: 'They enter the UTR', body: 'The payment reference from their bank app tells you which payment is theirs.', code: 'UTR', detail: '4356 7120 9981', status: 'Waiting for treasurer' },
  { title: 'The treasurer confirms', body: 'The receipt is issued, the ledger is posted, and B-402 lights up.', code: 'B-402', detail: 'December maintenance', status: 'Confirmed', lit: true },
];

const roles = [
  { title: 'Treasurer', body: 'Bills, late fees, expenses and write-offs in a double-entry ledger, with a trial balance and reports ready for the auditor.' },
  { title: 'Secretary', body: 'Notices, meetings with RSVPs, polls and society documents, shared with every flat in one place.' },
  { title: 'Residents', body: 'What they owe, what they have paid, and the complaints they raised with photos, on Android or any browser.' },
];

export const Landing: React.FC = () => {
  const { hash } = useLocation();

  // The router does not scroll to #demo by itself, and the public site links straight to it.
  useEffect(() => {
    if (hash) document.getElementById(hash.slice(1))?.scrollIntoView();
  }, [hash]);

  return (
    <div className="min-h-screen bg-[var(--color-page)] text-[var(--color-ink)]">
      <div className="overflow-hidden bg-[var(--lw-night)] text-[#F3F7F4]">
        <header className={`${wrap} flex items-center gap-5 py-5 sm:gap-7`}>
          <Link to="/" className="mr-auto flex min-h-11 items-center gap-3 text-[17px] sm:text-lg font-bold tracking-tight">
            <span className="h-[38px] w-[38px] shrink-0 rounded-[10px] bg-[var(--color-forest)] p-[3px]"><LogoMark /></span>
            ApartmentLedger
          </Link>
          <a href="#how" className="hidden py-3 text-[15px] text-[#C4D3CB] hover:text-white md:block">How it works</a>
          <a href="#roles" className="hidden py-3 text-[15px] text-[#C4D3CB] hover:text-white md:block">Who it's for</a>
          <Link to="/login" className="whitespace-nowrap py-3 text-[15px] text-[#C4D3CB] hover:text-white">Log in</Link>
          <a href="#demo" className="hidden h-11 items-center rounded-xl bg-[var(--lw-lit)] px-5 text-[15px] font-bold text-[var(--color-ink)] transition-colors hover:bg-[#FFD77A] sm:inline-flex">Book a demo</a>
        </header>

        <section className={`${wrap} grid items-end gap-12 pt-8 lg:grid-cols-2 lg:gap-14 lg:pt-14`}>
          <div className="self-center lg:pb-[72px]">
            <h1 className="text-[44px] sm:text-[60px] lg:text-[72px] xl:text-[76px] font-bold leading-none tracking-[-0.035em] text-balance">See which flats have paid, at a glance.</h1>
            <p className="mt-6 max-w-[480px] text-lg leading-relaxed text-[#C4D3CB] sm:text-[19px]">
              ApartmentLedger bills every flat, tracks each payment to your society's own UPI or bank account, and keeps the books as it goes.
            </p>
            <div className="mt-8 flex flex-wrap items-center gap-x-6 gap-y-3">
              <a href="#demo" className="inline-flex h-[54px] items-center rounded-xl bg-[var(--lw-lit)] px-7 text-[17px] font-bold text-[var(--color-ink)] transition-colors hover:bg-[#FFD77A]">Book a demo</a>
              <a href="#how" className="inline-flex min-h-11 items-center font-semibold underline underline-offset-[5px]">See how a payment works</a>
            </div>
          </div>
          <LitBuilding />
        </section>
        <div className="h-2.5 bg-[var(--lw-ledge)]" />
      </div>

      <section id="how" className={`${wrap} scroll-mt-4 py-20 lg:py-24`}>
        <h2 className={h2}>How one flat's light comes on</h2>
        <ol className="mt-10 grid gap-x-7 gap-y-10 sm:grid-cols-2 lg:mt-12 lg:grid-cols-4">
          {steps.map((s) => (
            <li key={s.title} className="lw-rise flex flex-col gap-5">
              <div className={`flex min-h-[148px] flex-col justify-between rounded-2xl p-5 shadow-[0_10px_30px_rgb(16_36_29/.08)] ${s.lit ? 'bg-[var(--lw-lit)]' : 'bg-white'}`}>
                <div className="flex justify-between gap-3 text-sm text-[#3D4A44]"><span className="mono">{s.code}</span><span className="text-right">{s.detail}</span></div>
                <div>
                  <p className="text-[32px] font-bold leading-tight tracking-tight">₹3,500</p>
                  <p className="text-sm text-[#3D4A44]">{s.status}</p>
                </div>
              </div>
              <div>
                <h3 className="text-xl font-bold tracking-tight">{s.title}</h3>
                <p className="mt-2 text-base leading-relaxed text-[#46524C] text-pretty">{s.body}</p>
              </div>
            </li>
          ))}
        </ol>
      </section>

      <section id="roles" className={`${wrap} scroll-mt-4 pb-20 lg:pb-24`}>
        <h2 className={`${h2} mb-8`}>One set of books, three views</h2>
        {roles.map((r) => (
          <div key={r.title} className="lw-rise grid gap-x-8 gap-y-2 border-t border-[#C9D6CE] py-7 md:grid-cols-2">
            <h3 className="text-[28px] font-bold tracking-tight">{r.title}</h3>
            <p className="text-lg leading-relaxed text-[#3D4A44]">{r.body}</p>
          </div>
        ))}
      </section>

      <section id="demo" className="bg-[var(--color-forest)] text-white">
        <div className={`${wrap} grid gap-10 py-16 lg:grid-cols-2 lg:gap-14 lg:py-20`}>
          <div>
            <h2 className={h2}>See it with your own society's flats</h2>
            <p className="mt-5 max-w-[420px] text-lg leading-relaxed text-[#D3E0D9]">Tell us about your society and we'll call to set up a walkthrough with your committee.</p>
            <p className="mt-6 text-base text-[#D3E0D9]">Ready to start now? <Link to="/register" className="font-semibold text-white underline underline-offset-[5px]">Register your society</Link></p>
          </div>
          <DemoRequestForm />
        </div>
      </section>

      <footer className="bg-[var(--lw-night)] text-[#C4D3CB]">
        <div className={`${wrap} flex flex-wrap gap-x-7 gap-y-2 py-6 text-[15px]`}>
          <span className="mr-auto py-2">&copy; {new Date().getFullYear()} ApartmentLedger</span>
          <a href="/privacy-policy.html" className="py-2 hover:text-white">Privacy</a>
          <Link to="/register" className="py-2 hover:text-white">Register society</Link>
          <Link to="/login" className="py-2 hover:text-white">Log in</Link>
        </div>
      </footer>
    </div>
  );
};
