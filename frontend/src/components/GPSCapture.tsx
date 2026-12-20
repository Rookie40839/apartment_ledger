import React, { useState } from 'react';
import { Button } from './ui/Button';

interface GPSCaptureProps {
  onCapture: (lat: number, lng: number, accuracy: number) => void;
  error?: string;
}

export const GPSCapture: React.FC<GPSCaptureProps> = ({ onCapture, error }) => {
  const [loading, setLoading] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);

  const handleCapture = () => {
    setLoading(true);
    setLocalError(null);

    if (!navigator.geolocation) {
      setLocalError('Geolocation is not supported by your browser');
      setLoading(false);
      return;
    }

    navigator.geolocation.getCurrentPosition(
      (position) => {
        setLoading(false);
        onCapture(position.coords.latitude, position.coords.longitude, position.coords.accuracy);
      },
      (geoError) => {
        setLoading(false);
        switch(geoError.code) {
          case geoError.PERMISSION_DENIED:
            setLocalError("Location permission denied. Please allow location access.");
            break;
          case geoError.POSITION_UNAVAILABLE:
            setLocalError("Location information is unavailable.");
            break;
          case geoError.TIMEOUT:
            setLocalError("The request to get user location timed out.");
            break;
          default:
            setLocalError("An unknown error occurred getting location.");
            break;
        }
      },
      {
        enableHighAccuracy: true,
        timeout: 10000,
        maximumAge: 0
      }
    );
  };

  return (
    <div className="w-full">
      <div className="bg-[var(--color-neutral-50)] border border-[var(--color-neutral-200)] rounded-lg p-6 flex flex-col items-center justify-center text-center">
        <div className="bg-[var(--color-primary-100)] p-3 rounded-full mb-4">
          <svg xmlns="http://www.w3.org/2000/svg" fill="none" viewBox="0 0 24 24" strokeWidth={1.5} stroke="currentColor" className="w-8 h-8 text-[var(--color-primary-600)]">
            <path strokeLinecap="round" strokeLinejoin="round" d="M15 10.5a3 3 0 11-6 0 3 3 0 016 0z" />
            <path strokeLinecap="round" strokeLinejoin="round" d="M19.5 10.5c0 7.142-7.5 11.25-7.5 11.25S4.5 17.642 4.5 10.5a7.5 7.5 0 1115 0z" />
          </svg>
        </div>
        <h3 className="text-lg font-medium text-[var(--color-neutral-900)] mb-2">Verify your location</h3>
        <p className="text-sm text-[var(--color-neutral-500)] mb-6 max-w-sm">
          We need to verify that you are currently at the society premises to complete registration.
        </p>
        
        <Button 
          type="button" 
          onClick={handleCapture} 
          isLoading={loading}
          className="w-full max-w-xs"
        >
          Use my location
        </Button>
      </div>
      
      {(error || localError) && (
        <p className="mt-2 text-sm text-[var(--color-danger)] text-center">{localError || error}</p>
      )}
    </div>
  );
};
