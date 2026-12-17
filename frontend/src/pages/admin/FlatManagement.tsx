import React, { useState, useEffect } from 'react';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { FlatAmounts } from '../../components/FlatAmounts';

interface FlatResident {
  id: string;
  fullName: string;
  email: string;
  aptCode: string;
  ownershipType: string;
  status: string;
}

interface Flat {
  id: string;
  flatNumber: string;
  block: string;
  floor: number;
  status: string;
  createdAt: string;
  residents: FlatResident[];
}

export const FlatManagement: React.FC = () => {
  const [flats, setFlats] = useState<Flat[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');
  
  const [isAdding, setIsAdding] = useState(false);
  const [newFlat, setNewFlat] = useState({ flatNumber: '', block: '', floor: '' });

  const [amountsOf, setAmountsOf] = useState<{ id: string; code: string } | null>(null);

  const fetchFlats = async () => {
    try {
      const response = await api.get('/admin/flats');
      setFlats(response.data);
    } catch (err) {
      setError(apiMessage(err, 'Failed to load flats.'));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchFlats();
  }, []);

  const handleAddFlat = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setSuccess('');
    
    try {
      await api.post('/admin/flats', {
        flatNumber: newFlat.flatNumber,
        block: newFlat.block || undefined,
        floor: newFlat.floor ? parseInt(newFlat.floor) : undefined
      });
      setSuccess('Flat added successfully!');
      setIsAdding(false);
      setNewFlat({ flatNumber: '', block: '', floor: '' });
      fetchFlats();
    } catch (err: any) {
      setError(err.response?.data?.message || 'Failed to add flat.');
    }
  };

  return (
    <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] p-6">
      <div className="flex justify-between items-center mb-6">
        <div>
          <h2 className="text-2xl font-bold text-[var(--color-neutral-900)]">Manage Flats</h2>
          <p className="text-[var(--color-neutral-500)] text-sm">Add and view all apartment units.</p>
        </div>
        <Button onClick={() => setIsAdding(!isAdding)}>
          {isAdding ? 'Cancel' : 'Add Flat'}
        </Button>
      </div>

      {error && <div className="mb-4 p-3 bg-red-50 text-red-700 text-sm rounded-lg border border-red-200">{error}</div>}
      {success && <div className="mb-4 p-3 bg-green-50 text-green-700 text-sm rounded-lg border border-green-200">{success}</div>}

      {amountsOf && <FlatAmounts key={amountsOf.id} flat={amountsOf} onClose={() => setAmountsOf(null)} />}

      {isAdding && (
        <form onSubmit={handleAddFlat} className="mb-8 p-4 bg-[var(--color-neutral-50)] rounded-lg border border-[var(--color-neutral-200)]">
          <h3 className="font-semibold text-lg mb-4">New Flat Details</h3>
          <div className="grid grid-cols-1 md:grid-cols-3 gap-4 mb-4">
            <Input 
              label="Flat Number *" 
              placeholder="e.g. 101, A-101" 
              value={newFlat.flatNumber} 
              onChange={(e) => setNewFlat({...newFlat, flatNumber: e.target.value})}
              required
            />
            <Input 
              label="Block / Building" 
              placeholder="e.g. A, B, Tower 1" 
              value={newFlat.block} 
              onChange={(e) => setNewFlat({...newFlat, block: e.target.value})}
            />
            <Input 
              label="Floor" 
              type="number"
              placeholder="e.g. 1" 
              value={newFlat.floor} 
              onChange={(e) => setNewFlat({...newFlat, floor: e.target.value})}
            />
          </div>
          <Button type="submit">Save Flat</Button>
        </form>
      )}

      {loading ? (
        <div className="text-center py-8">Loading flats...</div>
      ) : flats.length === 0 ? (
        <div className="text-center py-8 text-[var(--color-neutral-500)] bg-[var(--color-neutral-50)] rounded-lg border border-dashed border-[var(--color-neutral-300)]">
          No flats added yet. Click "Add Flat" to get started.
        </div>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="border-b border-[var(--color-neutral-200)] text-sm text-[var(--color-neutral-500)]">
                <th className="py-3 px-4 font-medium">Flat No</th>
                <th className="py-3 px-4 font-medium">Block</th>
                <th className="py-3 px-4 font-medium">Floor</th>
                <th className="py-3 px-4 font-medium">Status</th>
                <th className="py-3 px-4 font-medium">Resident(s)</th>
                <th className="py-3 px-4" />
              </tr>
            </thead>
            <tbody>
              {flats.map((flat) => (
                <tr key={flat.id} className="border-b border-[var(--color-neutral-100)] hover:bg-[var(--color-neutral-50)] transition-colors">
                  <td className="py-3 px-4 font-medium">{flat.flatNumber}</td>
                  <td className="py-3 px-4">{flat.block || '-'}</td>
                  <td className="py-3 px-4">{flat.floor !== null ? flat.floor : '-'}</td>
                  <td className="py-3 px-4">
                    <span className="inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-medium bg-blue-100 text-blue-800">
                      {flat.status}
                    </span>
                  </td>
                  <td className="py-3 px-4">
                    {flat.residents && flat.residents.length > 0 ? (
                      <div className="space-y-1">
                        {flat.residents.map(r => (
                          <div key={r.id} className="text-xs">
                            <span className="font-medium text-[var(--color-neutral-900)]">{r.fullName}</span>
                            <span className="text-[var(--color-neutral-500)]"> ({r.ownershipType}, {r.aptCode})</span>
                          </div>
                        ))}
                      </div>
                    ) : (
                      <span className="text-xs text-[var(--color-neutral-400)]">No resident mapped</span>
                    )}
                  </td>
                  <td className="py-3 px-4 text-right whitespace-nowrap">
                    <Button size="sm" variant="secondary" onClick={() => setAmountsOf({ id: flat.id, code: `${flat.block ? `${flat.block}-` : ''}${flat.flatNumber}` })}>
                      Monthly amount
                    </Button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
};
