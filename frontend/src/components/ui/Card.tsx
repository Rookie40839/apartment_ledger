import React from 'react';

interface CardProps {
  children: React.ReactNode;
  className?: string;
  variant?: 'default' | 'glass';
}

export const Card: React.FC<CardProps> = ({ children, className = '', variant = 'default' }) => {
  const variants = {
    default: 'card',
    glass: 'card'
  };

  return (
    <div className={`al-enter overflow-hidden ${variants[variant]} ${className}`}>
      {children}
    </div>
  );
};
