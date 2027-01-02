import React from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import type { useFlatOptions } from '../hooks/useFlatOptions';
import { canManageCommunity } from '../services/permissions';
import { Alert } from './ui/Kit';

/** Why a flat picker is empty: the flats did not load, or the society has none yet. Nothing otherwise. */
export const FlatsNotice: React.FC<{ options: ReturnType<typeof useFlatOptions> }> = ({ options }) => {
  const { role } = useAuth();
  if (options.error) {
    return <Alert>{options.error} <button type="button" className="font-semibold underline" onClick={options.reload}>Try again</button></Alert>;
  }
  if (!options.loaded || options.flats.length > 0) return null;
  return (
    <Alert kind="warning">
      No flats have been added yet.{' '}
      {canManageCommunity(role) ? <Link to="/admin/flats" className="font-semibold underline">Add flats</Link> : 'Ask an admin to add them.'}
    </Alert>
  );
};
