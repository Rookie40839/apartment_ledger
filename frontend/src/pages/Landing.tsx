import React from 'react';
import { Link } from 'react-router-dom';
import {
  ArrowRight, BookOpen, CalendarClock, FileText, LifeBuoy, MapPin, ReceiptText, Send, UserPlus, Wallet,
} from 'lucide-react';
import { CountUp, Entrance, AnimatedBar } from '../components/ui/motion';
import { IconTile } from '../components/ui/Design';
import { wholeRupees } from '../services/format';

/** The tilted layered ledger cards, the brand motif from the sign-in screens. */
const CardStack: React.FC<{ className?: string }> = ({ className = '' }) => (
  <div aria-hidden="true" className={`pointer-events-none absolute w-72 h-44 rotate-[12deg] ${className}`}>
    <div className="absolute inset-0 rounded-[26px] border border-[#D9C27A]/30 bg-[#D9C27A]/[0.10]" />
    <div className="absolute inset-0 translate-x-5 translate-y-5 rounded-[26px] border border-[#D9C27A]/30 bg-[#D9C27A]/[0.14]" />
    <div className="absolute inset-0 translate-x-10 translate-y-10 rounded-[26px] border border-[#D9C27A]/35 bg-[#D9C27A]/[0.20]" />
  </div>
);

/** A small preview of the resident home, built from the app's own pieces. Sample numbers only. */
const PhonePreview: React.FC = () => (
  <div className="relative mx-auto w-[300px] sm:w-[330px] rounded-[34px] border border-white/15 bg-[var(--color-page)] p-3 shadow-[0_30px_60px_rgb(0_0_0/.35)] al-enter" style={{ '--al-i': 2 } as React.CSSProperties}>
    <div className="rounded-[26px] bg-[var(--color-page)] p-3 space-y-3">
      <div className="flex items-center justify-between">
        <div>
          <p className="font-mono text-[10px] tracking-[0.14em] uppercase text-[var(--color-text-muted)]">Home · Resident</p>
          <p className="text-[17px] font-bold text-[var(--color-text)]">Welcome back, Priya</p>
        </div>
        <span className="grid place-items-center w-9 h-9 rounded-full bg-[var(--color-action-soft)] text-[12px] font-bold text-[var(--color-forest)]">PR</span>
      </div>
      <div className="relative overflow-hidden rounded-[20px] bg-[linear-gradient(135deg,#24503F,#1F473A_50%,#14382C)] p-4 text-white">
        <p className="font-mono text-[10px] tracking-[0.14em] uppercase text-white/70">Amount due · GRE000042</p>
        <p className="mt-1 text-[30px] font-bold leading-tight tnum"><CountUp value={350000} format={wholeRupees} /></p>
        <p className="text-[12px] text-white/75">December maintenance · due 10 Jan</p>
        <div className="mt-3"><AnimatedBar value={0.62} height={5} color="#D9C27A" track="rgb(255 255 255 / .18)" i={3} /></div>
        <span className="mt-3 inline-flex items-center gap-1.5 rounded-full bg-white px-3 py-1.5 text-[12px] font-semibold text-[var(--color-forest)]">
          Pay now <ArrowRight size={13} />
        </span>
      </div>
      <div className="grid grid-cols-2 gap-2">
        {([['Open complaints', 1], ['New notices', 3]] as const).map(([label, n]) => (
          <div key={label} className="card p-3">
            <p className="text-[11px] text-[var(--color-text-muted)]">{label}</p>
            <p className="text-[20px] font-bold text-[var(--color-text)] tnum"><CountUp value={n} /></p>
          </div>
        ))}
      </div>
      <div className="card p-3 flex items-center gap-3">
        <IconTile icon={CalendarClock} size={32} />
        <div className="min-w-0">
          <p className="text-[13px] font-semibold text-[var(--color-text)] truncate">Annual general meeting</p>
          <p className="text-[11px] text-[var(--color-text-muted)]">Sun 11 Jan · Clubhouse</p>
        </div>
      </div>
    </div>
  </div>
);

const features = [
  { icon: ReceiptText, title: 'Monthly bills and late fees', body: 'Generate every flat\'s bill in one go. Late fees follow your society\'s rule, flat or a percentage of what is unpaid.' },
  { icon: Wallet, title: 'Pay the society directly', body: 'Residents pay your UPI ID or bank account and enter the UTR. The treasurer confirms it. No gateway, no fees.' },
  { icon: BookOpen, title: 'A real double-entry ledger', body: 'Every bill, payment, expense and write-off lands in the society ledger, with a trial balance and reports.' },
  { icon: LifeBuoy, title: 'Helpdesk with photos', body: 'Residents raise complaints with photos. Staff assign, update and resolve them, and residents see every step.' },
  { icon: CalendarClock, title: 'Notices, meetings and polls', body: 'Post notices, call meetings with RSVPs, run polls and keep discussions in one place.' },
  { icon: FileText, title: 'Society documents', body: 'Bye-laws, minutes and circulars, sorted by category and pinned where residents will see them.' },
];

const steps = [
  { icon: MapPin, title: 'Register your society', body: 'Add the address, capture its location from the gate and create your admin account.' },
  { icon: UserPlus, title: 'Invite residents', body: 'Send each flat an invite. It only works for the email it was sent to.' },
  { icon: Send, title: 'Collect and track dues', body: 'Bills go out, residents pay and enter the UTR, and the ledger keeps itself up to date.' },
];

export const Landing: React.FC = () => (
  <div className="min-h-screen bg-[var(--color-page)] text-[var(--color-text)]">
    {/* Navigation */}
    <nav className="sticky top-0 z-50 border-b border-[var(--color-border)]/70 bg-[var(--color-page)]/85 backdrop-blur-md">
      <div className="max-w-6xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between">
        <Link to="/" className="flex items-center gap-2.5">
          <span className="grid place-items-center w-9 h-9 rounded-[10px] bg-[var(--color-forest)] text-[#D9C27A] text-[13px] font-bold italic">AL</span>
          <span className="text-[16px] sm:text-[17px] font-bold tracking-tight">ApartmentLedger</span>
        </Link>
        <div className="flex items-center gap-2 sm:gap-4">
          <Link to="/login" className="whitespace-nowrap px-2 sm:px-3 py-2 text-sm font-semibold text-[var(--color-neutral-600)] hover:text-[var(--color-text)] transition-colors">Log in</Link>
          <Link to="/register" className="inline-flex items-center h-10 px-4 rounded-[var(--radius-button)] bg-[var(--color-forest)] text-white text-sm font-semibold whitespace-nowrap shadow-[0_6px_14px_rgb(31_71_58/.25)] hover:bg-[var(--color-ink)] transition-colors">
            Register<span className="hidden sm:inline">&nbsp;society</span>
          </Link>
        </div>
      </div>
    </nav>

    {/* Hero */}
    <section className="relative overflow-hidden bg-[linear-gradient(135deg,#24503F_0%,#1F473A_45%,#122E24_100%)] text-white">
      <CardStack className="-left-24 top-10 opacity-60" />
      <CardStack className="right-[-60px] bottom-[-40px] opacity-70" />
      <div className="relative max-w-6xl mx-auto px-4 sm:px-6 py-16 lg:py-24 grid gap-12 lg:grid-cols-[minmax(0,1.1fr)_minmax(0,1fr)] items-center">
        <div>
          <p className="font-mono text-[11px] tracking-[0.16em] uppercase text-[#D9C27A] al-enter">For housing societies · Android and web</p>
          <h1 className="mt-4 text-[40px] sm:text-[52px] lg:text-[60px] font-bold leading-[1.05] tracking-tight al-enter" style={{ '--al-i': 1 } as React.CSSProperties}>
            Society accounts, dues and community, in one ledger.
          </h1>
          <p className="mt-5 max-w-xl text-[17px] leading-relaxed text-white/80 al-enter" style={{ '--al-i': 2 } as React.CSSProperties}>
            Bills, payments, expenses, complaints and notices for every flat, with an apartment code on each record so nothing gets mixed up.
          </p>
          <div className="mt-8 flex flex-wrap gap-3 al-enter" style={{ '--al-i': 3 } as React.CSSProperties}>
            <Link to="/register" className="group inline-flex items-center gap-2 h-12 px-6 rounded-[var(--radius-button)] bg-white text-[var(--color-forest)] font-semibold shadow-[0_10px_24px_rgb(0_0_0/.25)] hover:-translate-y-0.5 transition-transform">
              Register your society <ArrowRight size={18} className="transition-transform group-hover:translate-x-0.5" />
            </Link>
            <Link to="/login" className="inline-flex items-center gap-2 h-12 px-6 rounded-[var(--radius-button)] border border-white/30 text-white font-semibold hover:bg-white/10 transition-colors">
              Log in
            </Link>
          </div>
          <p className="mt-4 text-[13px] text-white/60 al-enter" style={{ '--al-i': 4 } as React.CSSProperties}>Residents join with the invite their society sends them.</p>
        </div>
        <PhonePreview />
      </div>
    </section>

    {/* Features */}
    <section className="max-w-6xl mx-auto px-4 sm:px-6 py-20">
      <p className="font-mono text-[11px] tracking-[0.16em] uppercase text-[var(--color-action)]">What it does</p>
      <h2 className="mt-2 text-[30px] sm:text-[36px] font-bold tracking-tight max-w-2xl">Everything a managing committee keeps track of, for residents and staff.</h2>
      <div className="mt-10 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {features.map((f, i) => (
          <Entrance key={f.title} i={i} className="h-full">
            <div className="card card-hover h-full p-6">
              <IconTile icon={f.icon} size={44} />
              <h3 className="mt-4 text-[17px] font-bold">{f.title}</h3>
              <p className="mt-2 text-[14.5px] leading-relaxed text-[var(--color-neutral-600)]">{f.body}</p>
            </div>
          </Entrance>
        ))}
      </div>
    </section>

    {/* How it works */}
    <section className="bg-[#E4EBE6] border-y border-[var(--color-border)]/70">
      <div className="max-w-6xl mx-auto px-4 sm:px-6 py-20">
        <p className="font-mono text-[11px] tracking-[0.16em] uppercase text-[var(--color-action)]">How it works</p>
        <h2 className="mt-2 text-[30px] sm:text-[36px] font-bold tracking-tight">Up and running in three steps.</h2>
        <ol className="mt-10 grid gap-4 md:grid-cols-3">
          {steps.map((s, i) => (
            <Entrance key={s.title} i={i} as="li" className="h-full">
              <div className="card h-full p-6">
                <div className="flex items-center justify-between">
                  <IconTile icon={s.icon} size={40} />
                  <span className="font-mono text-[28px] font-bold text-[var(--color-border)]">0{i + 1}</span>
                </div>
                <h3 className="mt-4 text-[17px] font-bold">{s.title}</h3>
                <p className="mt-2 text-[14.5px] leading-relaxed text-[var(--color-neutral-600)]">{s.body}</p>
              </div>
            </Entrance>
          ))}
        </ol>
      </div>
    </section>

    {/* Closing call to action */}
    <section className="max-w-6xl mx-auto px-4 sm:px-6 py-20">
      <div className="relative overflow-hidden rounded-[28px] bg-[linear-gradient(135deg,#24503F,#1F473A_50%,#14382C)] px-8 py-12 sm:px-12 text-white">
        <CardStack className="right-[-40px] top-[-30px] opacity-70" />
        <h2 className="relative text-[28px] sm:text-[34px] font-bold tracking-tight max-w-xl">Bring your society's books into one place.</h2>
        <p className="relative mt-3 max-w-lg text-white/80">Register the society, invite the committee and residents, and send the first month's bills.</p>
        <div className="relative mt-7 flex flex-wrap gap-3">
          <Link to="/register" className="inline-flex items-center gap-2 h-12 px-6 rounded-[var(--radius-button)] bg-white text-[var(--color-forest)] font-semibold hover:-translate-y-0.5 transition-transform">
            Register your society <ArrowRight size={18} />
          </Link>
          <Link to="/login" className="inline-flex items-center h-12 px-6 rounded-[var(--radius-button)] border border-white/30 font-semibold hover:bg-white/10 transition-colors">Log in</Link>
        </div>
      </div>
    </section>

    <footer className="border-t border-[var(--color-border)]/70">
      <div className="max-w-6xl mx-auto px-4 sm:px-6 py-8 flex flex-col sm:flex-row gap-3 items-center justify-between text-[13px] text-[var(--color-text-muted)]">
        <div className="flex items-center gap-2">
          <span className="grid place-items-center w-7 h-7 rounded-[8px] bg-[var(--color-forest)] text-[#D9C27A] text-[11px] font-bold italic">AL</span>
          <span>&copy; {new Date().getFullYear()} ApartmentLedger</span>
        </div>
        <div className="flex gap-5">
          <Link to="/login" className="hover:text-[var(--color-text)]">Log in</Link>
          <Link to="/register" className="hover:text-[var(--color-text)]">Register society</Link>
        </div>
      </div>
    </footer>
  </div>
);
