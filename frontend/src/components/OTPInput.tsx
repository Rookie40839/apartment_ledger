import React, { useState, useRef, useEffect } from 'react';

interface OTPInputProps {
  length?: number;
  onComplete: (otp: string) => void;
  isLoading?: boolean;
}

export const OTPInput: React.FC<OTPInputProps> = ({ length = 6, onComplete, isLoading = false }) => {
  const [otp, setOtp] = useState<string[]>(new Array(length).fill(''));
  const inputRefs = useRef<(HTMLInputElement | null)[]>([]);

  useEffect(() => {
    if (inputRefs.current[0]) {
      inputRefs.current[0].focus();
    }
  }, []);

  const handleChange = (element: HTMLInputElement, index: number) => {
    if (isNaN(Number(element.value))) return false;

    setOtp([...otp.map((d, idx) => (idx === index ? element.value : d))]);

    // Focus next input
    if (element.nextSibling && element.value !== '') {
      (element.nextSibling as HTMLInputElement).focus();
    }
  };

  const handleKeyDown = (e: React.KeyboardEvent<HTMLInputElement>, index: number) => {
    if (e.key === 'Backspace') {
      if (otp[index] === '' && e.currentTarget.previousSibling) {
        (e.currentTarget.previousSibling as HTMLInputElement).focus();
      }
    }
  };

  useEffect(() => {
    const enteredOtp = otp.join('');
    if (enteredOtp.length === length) {
      onComplete(enteredOtp);
    }
  }, [otp, length, onComplete]);

  return (
    <div className="flex justify-between gap-2">
      {otp.map((data, index) => {
        return (
          <input
            className={`w-12 h-14 text-center text-xl font-semibold rounded-lg border focus:outline-none focus:ring-2 focus:ring-[var(--color-primary-500)] focus:border-transparent transition-all ${
              isLoading ? 'opacity-50 cursor-not-allowed' : 'bg-white'
            }`}
            type="text"
            name="otp"
            maxLength={1}
            key={index}
            value={data}
            onChange={e => handleChange(e.target, index)}
            onKeyDown={e => handleKeyDown(e, index)}
            onFocus={e => e.target.select()}
            disabled={isLoading}
            ref={el => { inputRefs.current[index] = el; }}
          />
        );
      })}
    </div>
  );
};
