import React from 'react';

interface BadgeProps {
  children: React.ReactNode;
  variant?: 'primary' | 'success' | 'warning' | 'danger' | 'neutral';
  className?: string;
}

export const Badge: React.FC<BadgeProps> = ({ children, variant = 'primary', className = '' }) => {
  const variants = {
    primary: 'bg-[var(--color-primary-100)] text-[var(--color-primary-800)]',
    success: 'bg-[var(--color-accent-100)] text-[var(--color-accent-800)]',
    warning: 'bg-yellow-100 text-yellow-800',
    danger: 'bg-red-100 text-red-800',
    neutral: 'bg-[var(--color-neutral-100)] text-[var(--color-neutral-800)]'
  };

  // Note: we might need to add --color-accent-100 and --color-accent-800 to our index.css
  // For now using Tailwind's default emerald-100/emerald-800 equivalents if custom ones aren't defined.

  return (
    <span className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-medium ${variants[variant]} ${className}`}>
      {children}
    </span>
  );
};
