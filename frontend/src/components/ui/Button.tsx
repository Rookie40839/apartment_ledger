import React from 'react';

interface ButtonProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: 'primary' | 'secondary' | 'danger' | 'ghost';
  size?: 'sm' | 'md' | 'lg';
  isLoading?: boolean;
}

export const Button = React.forwardRef<HTMLButtonElement, ButtonProps>(
  ({ className = '', variant = 'primary', size = 'md', isLoading = false, children, disabled, ...props }, ref) => {
    
    const baseStyles = "inline-flex items-center justify-center gap-1.5 font-semibold rounded-[var(--radius-button)] transition-[background-color,transform,box-shadow] duration-150 active:scale-[0.98] focus:outline-none focus-visible:ring-2 focus-visible:ring-offset-2 disabled:opacity-50 disabled:pointer-events-none";
    
    const variants = {
      primary: "bg-[var(--color-forest)] text-white shadow-[0_4px_12px_rgb(20_56_44/0.22)] hover:bg-[var(--color-ink)] focus-visible:ring-[var(--color-action)]",
      secondary: "bg-[var(--color-surface)] text-[var(--color-text)] border border-[var(--color-border)] hover:bg-[var(--color-page)] focus-visible:ring-[var(--color-action)]",
      danger: "bg-[var(--color-danger)] text-white hover:bg-[var(--color-overdue)] focus-visible:ring-[var(--color-danger)]",
      ghost: "bg-transparent text-[var(--color-text-muted)] hover:bg-[var(--color-action-soft)] hover:text-[var(--color-forest)] focus-visible:ring-[var(--color-action)]"
    };

    const sizes = {
      sm: "px-3 h-9 text-sm",
      // 48 px: the token's button height, and a comfortable tap target on a phone.
      md: "px-5 h-12 text-[15px]",
      lg: "px-6 h-14 text-base"
    };

    return (
      <button
        ref={ref}
        className={`${baseStyles} ${variants[variant]} ${sizes[size]} ${className}`}
        disabled={disabled || isLoading}
        {...props}
      >
        {isLoading && (
          <svg className="animate-spin -ml-1 mr-2 h-4 w-4 text-current" xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24">
            <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4"></circle>
            <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4zm2 5.291A7.962 7.962 0 014 12H0c0 3.042 1.135 5.824 3 7.938l3-2.647z"></path>
          </svg>
        )}
        {children}
      </button>
    );
  }
);

Button.displayName = 'Button';
