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

  // Fire once per completed code. Callers pass a new onComplete on every render, so it must not
  // re-trigger this (it used to, sending the same code again after each re-render).
  const onCompleteRef = useRef(onComplete);
  useEffect(() => {
    onCompleteRef.current = onComplete;
  }, [onComplete]);
  useEffect(() => {
    const enteredOtp = otp.join('');
    if (enteredOtp.length === length) {
      onCompleteRef.current(enteredOtp);
    }
  }, [otp, length]);

  return (
    <div className="flex justify-between gap-2">
      {otp.map((data, index) => {
        return (
          <input
            className={`w-12 h-14 text-center text-xl font-semibold rounded-lg border focus:outline-none focus:ring-2 focus:ring-[var(--color-primary-500)] focus:border-transparent transition-all ${
              isLoading ? 'opacity-50 cursor-not-allowed' : 'bg-white'
            }`}
            type="text"
            inputMode="numeric"
            autoComplete={index === 0 ? 'one-time-code' : 'off'}
            aria-label={`Digit ${index + 1}`}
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
