import React, { useEffect, useMemo, useState } from 'react';
import { Download, FileText, Star } from 'lucide-react';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';
import { Chips, IconTile, PageHeader, SearchField, SectionHeader, Surface } from '../../components/ui/Design';
import { Alert, Empty } from '../../components/ui/Kit';

interface SocietyDocument {
  id: string;
  title: string;
  description?: string | null;
  categoryId?: string | null;
  fileName?: string | null;
  uploadedAt: string;
  sizeBytes?: number | null;
  pinned?: boolean;
}

interface Category {
  id: string;
  name: string;
}

const size = (bytes?: number | null) =>
  !bytes ? '' : bytes >= 1e6 ? `${(bytes / 1e6).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1e3))} KB`;

const DocRow: React.FC<{ d: SocietyDocument; category?: string; onOpen: (d: SocietyDocument) => void; busy: boolean }> = ({ d, category, onOpen, busy }) => (
  <li className="flex items-center gap-3 py-3.5">
    <IconTile icon={FileText} tone="red" size={40} />
    <div className="flex-1 min-w-0">
      <p className="text-[15px] font-semibold text-[var(--color-text)] truncate">{d.title}</p>
      <p className="text-xs text-[var(--color-text-muted)] truncate">
        {[category, new Date(d.uploadedAt).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }), size(d.sizeBytes)].filter(Boolean).join(' · ')}
      </p>
    </div>
    <button
      type="button"
      onClick={() => onOpen(d)}
      disabled={busy}
      aria-label={`Download ${d.title}`}
      className="p-2.5 rounded-lg text-[var(--color-text-muted)] hover:bg-[var(--color-page)] hover:text-[var(--color-text)] disabled:opacity-50"
    >
      <Download size={19} />
    </button>
  </li>
);

export const ResidentDocuments: React.FC = () => {
  const [documents, setDocuments] = useState<SocietyDocument[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [query, setQuery] = useState('');
  const [cat, setCat] = useState('ALL');
  const [busy, setBusy] = useState<string | null>(null);

  useEffect(() => {
    Promise.all([
      api.get<SocietyDocument[]>('/resident/documents'),
      api.get<Category[]>('/resident/documents/categories').catch(() => ({ data: [] as Category[] })),
    ])
      .then(([d, c]) => {
        setDocuments(d.data);
        setCategories(c.data);
      })
      .catch((e) => setError(apiMessage(e, 'Could not load the documents.')))
      .finally(() => setLoading(false));
  }, []);

  const catName = useMemo(() => Object.fromEntries(categories.map((c) => [c.id, c.name])), [categories]);

  const open = async (d: SocietyDocument) => {
    setBusy(d.id);
    setError('');
    try {
      const res = await api.get<{ url: string }>(`/resident/documents/${d.id}/download`);
      window.open(res.data.url, '_blank', 'noopener');
    } catch (e) {
      setError(apiMessage(e, 'Could not open the document.'));
    } finally {
      setBusy(null);
    }
  };

  const q = query.trim().toLowerCase();
  const shown = documents.filter(
    (d) => (cat === 'ALL' || d.categoryId === cat) && (!q || d.title.toLowerCase().includes(q) || (d.description ?? '').toLowerCase().includes(q)),
  );
  const pinned = shown.filter((d) => d.pinned);

  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Documents · Resident" title="Documents" subtitle="Bylaws, minutes, certificates and agreements." />
      {error && <Alert>{error}</Alert>}

      <SearchField placeholder="Search title or description" value={query} onChange={(e) => setQuery(e.target.value)} aria-label="Search documents" />
      <Chips value={cat} onChange={setCat} options={[['ALL', 'All'], ...categories.map((c) => [c.id, c.name] as const)]} />

      {loading ? (
        <Empty>Loading...</Empty>
      ) : (
        <>
          {pinned.length > 0 && (
            <section>
              <SectionHeader title="Pinned" icon={Star} />
              <Surface i={1} className="py-1">
                <ul className="divide-y divide-[var(--color-border)]">
                  {pinned.map((d) => <DocRow key={d.id} d={d} category={catName[d.categoryId ?? '']} onOpen={open} busy={busy === d.id} />)}
                </ul>
              </Surface>
            </section>
          )}
          <section>
            <SectionHeader title="All documents" trailing={`${shown.length} file${shown.length === 1 ? '' : 's'}`} />
            <Surface i={2} className="py-1">
              {shown.length === 0 ? (
                <Empty>{documents.length === 0 ? 'No documents available.' : 'No documents match.'}</Empty>
              ) : (
                <ul className="divide-y divide-[var(--color-border)]">
                  {shown.map((d) => <DocRow key={d.id} d={d} category={catName[d.categoryId ?? '']} onOpen={open} busy={busy === d.id} />)}
                </ul>
              )}
            </Surface>
          </section>
        </>
      )}
    </div>
  );
};
