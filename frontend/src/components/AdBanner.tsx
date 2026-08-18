import React from 'react';

export const AdBanner: React.FC = () => {
  // Read role from local storage to check if auditor. In a real app, might come from context.
  const role = localStorage.getItem('role');
  
  if (role === 'AUDITOR') {
    return null; // Auditors don't see ads
  }

  return (
    <div className="w-full bg-[var(--color-neutral-100)] border-y border-[var(--color-neutral-200)] py-2 my-6 flex justify-center items-center min-h-[90px]">
      <div className="text-[var(--color-neutral-400)] text-sm italic">
        Advertisement Placeholder (728x90)
      </div>
    </div>
  );
};
