import React from 'react';
import { Link } from 'react-router-dom';
import { Building2, ShieldCheck, CreditCard, Users, ArrowRight } from 'lucide-react';

export const Landing: React.FC = () => {
  return (
    <div className="min-h-screen bg-white">
      {/* Navigation */}
      <nav className="border-b border-[var(--color-neutral-200)] bg-white/80 backdrop-blur-md sticky top-0 z-50">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="flex justify-between h-16 items-center">
            <div className="flex items-center gap-2">
              <div className="bg-[var(--color-primary-600)] p-2 rounded-lg text-white">
                <Building2 size={24} />
              </div>
              <span className="text-xl font-bold text-[var(--color-neutral-900)]">Apartment Ledger</span>
            </div>
            <div className="flex items-center gap-4">
              <Link to="/login" className="text-[var(--color-neutral-600)] hover:text-[var(--color-neutral-900)] font-medium transition-colors">
                Log In
              </Link>
              <Link to="/register" className="h-11 bg-[var(--color-forest)] text-white px-5 rounded-[var(--radius-button)] font-semibold hover:bg-[var(--color-ink)] transition-colors">
                Register Society
              </Link>
            </div>
          </div>
        </div>
      </nav>

      {/* Hero Section */}
      <section className="relative pt-20 pb-32 overflow-hidden">
        <div className="absolute inset-0 bg-gradient-to-br from-[var(--color-primary-50)] to-white -z-10" />
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 text-center">
          <h1 className="text-5xl md:text-6xl font-extrabold text-[var(--color-neutral-900)] tracking-tight mb-6">
            Modernize Your <span className="text-[var(--color-primary-600)]">Society Management</span>
          </h1>
          <p className="mt-4 text-xl text-[var(--color-neutral-600)] max-w-3xl mx-auto mb-10 leading-relaxed">
            A comprehensive, transparent, and secure platform for managing billing, community engagement, complaints, and accounting—all in one place.
          </p>
          <div className="flex justify-center gap-4">
            <Link to="/register" className="inline-flex items-center justify-center bg-[var(--color-primary-600)] text-white px-8 py-3 rounded-lg font-semibold text-lg hover:bg-[var(--color-primary-700)] shadow-lg hover:shadow-xl transition-all transform hover:-translate-y-1">
              Get Started
              <ArrowRight className="ml-2 h-5 w-5" />
            </Link>
          </div>
        </div>
      </section>

      {/* Features Section */}
      <section className="py-24 bg-[var(--color-neutral-50)] border-t border-[var(--color-neutral-100)]">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="text-center mb-16">
            <h2 className="text-3xl font-bold text-[var(--color-neutral-900)]">Everything you need for seamless management</h2>
          </div>
          
          <div className="grid md:grid-cols-3 gap-12">
            {/* Feature 1 */}
            <div className="bg-white p-8 rounded-2xl shadow-sm border border-[var(--color-neutral-200)] hover:shadow-md transition-shadow">
              <div className="bg-[var(--color-primary-100)] w-14 h-14 rounded-xl flex items-center justify-center mb-6 text-[var(--color-primary-600)]">
                <CreditCard size={28} />
              </div>
              <h3 className="text-xl font-bold text-[var(--color-neutral-900)] mb-3">Billing & Payments</h3>
              <p className="text-[var(--color-neutral-600)] leading-relaxed">
                Automated bill generation, instant payment recording, and comprehensive ledgers for every resident. Say goodbye to manual spreadsheets.
              </p>
            </div>

            {/* Feature 2 */}
            <div className="bg-white p-8 rounded-2xl shadow-sm border border-[var(--color-neutral-200)] hover:shadow-md transition-shadow">
              <div className="bg-[var(--color-accent-100)] w-14 h-14 rounded-xl flex items-center justify-center mb-6 text-[var(--color-accent-600)]">
                <ShieldCheck size={28} />
              </div>
              <h3 className="text-xl font-bold text-[var(--color-neutral-900)] mb-3">Secure Verification</h3>
              <p className="text-[var(--color-neutral-600)] leading-relaxed">
                Robust role-based access control and GPS-verified resident registrations ensure that your community portal remains secure and authentic.
              </p>
            </div>

            {/* Feature 3 */}
            <div className="bg-white p-8 rounded-2xl shadow-sm border border-[var(--color-neutral-200)] hover:shadow-md transition-shadow">
              <div className="bg-[var(--color-warning-100)] w-14 h-14 rounded-xl flex items-center justify-center mb-6 text-[var(--color-warning-600)]">
                <Users size={28} />
              </div>
              <h3 className="text-xl font-bold text-[var(--color-neutral-900)] mb-3">Community Hub</h3>
              <p className="text-[var(--color-neutral-600)] leading-relaxed">
                Foster a thriving neighborhood with unified notice boards, easy complaint tracking, and shared document repositories.
              </p>
            </div>
          </div>
        </div>
      </section>

      {/* Footer */}
      <footer className="bg-white border-t border-[var(--color-neutral-200)] py-12">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 text-center text-[var(--color-neutral-500)]">
          <p>&copy; {new Date().getFullYear()} Apartment Ledger. All rights reserved.</p>
        </div>
      </footer>
    </div>
  );
};
