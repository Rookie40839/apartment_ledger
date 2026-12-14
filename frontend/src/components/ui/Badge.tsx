import React from 'react';

interface BadgeProps {
  children: React.ReactNode;
  variant?: 'primary' | 'success' | 'warning' | 'danger' | 'neutral';
  className?: string;
}

export const Badge: React.FC<BadgeProps> = ({ children, variant = 'primary', className = '' }) => {
  const variants = {
    primary: 'bg-[var(--color-primary-100)] text-[var(--color-primary-800)]',
    success: 'bg-[var(--color-action-soft)] text-[var(--color-forest)]',
    warning: 'bg-[var(--color-warning-soft)] text-[#6B5A1E]',
    danger: 'bg-[var(--color-danger-soft)] text-[var(--color-danger)]',
    neutral: 'bg-[var(--color-neutral-100)] text-[var(--color-neutral-800)]'
  };

  return (
    <span className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-medium ${variants[variant]} ${className}`}>
      {children}
    </span>
  );
};
