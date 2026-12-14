import React, { useEffect } from 'react';

interface ModalProps {
  isOpen: boolean;
  onClose: () => void;
  title?: string;
  children: React.ReactNode;
}

export const Modal: React.FC<ModalProps> = ({ isOpen, onClose, title, children }) => {
  useEffect(() => {
    if (isOpen) {
      document.body.style.overflow = 'hidden';
    } else {
      document.body.style.overflow = 'unset';
    }
    return () => {
      document.body.style.overflow = 'unset';
    };
  }, [isOpen]);

  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4">
      {/* Backdrop */}
      <div 
        className="fixed inset-0 bg-[var(--color-ink)]/50 transition-opacity"
        onClick={onClose}
      ></div>

      {/* Modal Panel */}
      <div role="dialog" aria-modal="true" aria-label={title} className="relative bg-[var(--color-surface)] rounded-[var(--radius-dialog)] shadow-2xl w-full max-w-md max-h-[90vh] overflow-y-auto p-6">
        {title && (
          <div className="flex justify-between items-center mb-4">
            <h3 className="text-xl font-bold text-[var(--color-text)]">{title}</h3>
            <button
              onClick={onClose}
              aria-label="Close"
              className="text-[var(--color-neutral-400)] hover:text-[var(--color-neutral-600)] transition-colors"
            >
              <svg xmlns="http://www.w3.org/2000/svg" className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
              </svg>
            </button>
          </div>
        )}
        {children}
      </div>
    </div>
  );
};
