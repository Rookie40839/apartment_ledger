import React from 'react';

interface CardProps {
  children: React.ReactNode;
  className?: string;
  variant?: 'default' | 'glass';
}

export const Card: React.FC<CardProps> = ({ children, className = '', variant = 'default' }) => {
  const variants = {
    default: 'bg-white shadow-sm border border-[var(--color-neutral-200)]',
    glass: 'bg-white/70 backdrop-blur-md border border-white/20 shadow-xl'
  };

  return (
    <div className={`rounded-2xl overflow-hidden ${variants[variant]} ${className}`}>
      {children}
    </div>
  );
};
