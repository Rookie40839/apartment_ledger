import React from 'react';

interface CardProps {
  children: React.ReactNode;
  className?: string;
  variant?: 'default' | 'glass';
}

export const Card: React.FC<CardProps> = ({ children, className = '', variant = 'default' }) => {
  const variants = {
    default: 'bg-[var(--color-surface)] border border-[var(--color-border)]',
    glass: 'bg-[var(--color-surface)] border border-[var(--color-border)] shadow-sm'
  };

  return (
    <div className={`rounded-[var(--radius-card)] overflow-hidden ${variants[variant]} ${className}`}>
      {children}
    </div>
  );
};
