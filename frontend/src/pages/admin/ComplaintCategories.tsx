import React, { useState } from 'react';
import { Button } from '../../components/ui/Button';
import { Alert, Field, Loading, Panel, Pill, Table, Td, Th } from '../../components/ui/Kit';
import { inputCls } from '../../components/ui/styles';
import { useLoad } from '../../hooks/useLoad';
import api from '../../services/api';
import { apiMessage } from '../../services/errors';

/** HD-002: what residents can file a complaint under. Turning one off keeps the complaints already filed. */

const base = '/admin/helpdesk/categories';

interface Category {
  id: string;
  name: string;
  active: boolean;
}

export const ComplaintCategories: React.FC = () => {
  const list = useLoad(async () => (await api.get<Category[]>(base)).data);
  const [name, setName] = useState('');
  const [editing, setEditing] = useState<{ id: string; name: string } | null>(null);
  const [busy, setBusy] = useState('');
  const [error, setError] = useState('');

  const run = async (key: string, action: () => Promise<unknown>, done?: () => void) => {
    setBusy(key);
    setError('');
    try {
      await action();
      done?.();
      await list.reload();
    } catch (e) {
      setError(apiMessage(e, 'Could not save the category.'));
    } finally {
      setBusy('');
    }
  };

  const add = (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim()) return setError('Type a name for the category.');
    run('add', () => api.post(base, { name: name.trim() }), () => setName(''));
  };

  const rename = (e: React.FormEvent) => {
    e.preventDefault();
    if (!editing) return;
    if (!editing.name.trim()) return setError('Type a name for the category.');
    run(editing.id, () => api.put(`${base}/${editing.id}`, { name: editing.name.trim() }), () => setEditing(null));
  };

  const rows = [...(list.data ?? [])].sort((a, b) => a.name.localeCompare(b.name));

  return (
    <Panel title="Complaint categories">
      <div className="space-y-4">
        <p className="text-sm text-[var(--color-text-muted)]">Residents choose one of these when they raise a complaint. Turning one off hides it from new complaints.</p>
        {(error || list.error) && <Alert>{error || list.error}</Alert>}
        {list.data && !rows.some((c) => c.active) && (
          <Alert kind="warning">No category is on, so residents cannot raise complaints.</Alert>
        )}
        <form onSubmit={add} className="flex flex-wrap items-end gap-3" noValidate>
          <Field label="New category">
            <input className={inputCls} value={name} maxLength={100} placeholder="Parking" onChange={(e) => setName(e.target.value)} />
          </Field>
          <Button type="submit" isLoading={busy === 'add'} disabled={!!busy}>Add</Button>
        </form>
        {!list.data && list.loading ? <Loading /> : rows.length > 0 && (
          <Table head={<><Th>Name</Th><Th>Status</Th><Th right>Actions</Th></>}>
            {rows.map((c) => (
              <tr key={c.id}>
                <Td>
                  {editing?.id === c.id ? (
                    <form id={`rename-${c.id}`} onSubmit={rename}>
                      <input className={inputCls} aria-label={`New name for ${c.name}`} value={editing.name} maxLength={100} autoFocus onChange={(e) => setEditing({ id: c.id, name: e.target.value })} />
                    </form>
                  ) : c.name}
                </Td>
                <Td><Pill tone={c.active ? 'green' : 'grey'}>{c.active ? 'On' : 'Off'}</Pill></Td>
                <Td right>
                  <div className="flex flex-wrap justify-end gap-2">
                    {editing?.id === c.id ? (
                      <>
                        <Button size="sm" variant="ghost" disabled={!!busy} onClick={() => setEditing(null)}>Cancel</Button>
                        <Button key="save" size="sm" type="submit" form={`rename-${c.id}`} isLoading={busy === c.id} disabled={!!busy}>Save</Button>
                      </>
                    ) : (
                      <>
                        <Button size="sm" variant="ghost" disabled={!!busy} aria-label={`Rename ${c.name}`} onClick={() => setEditing({ id: c.id, name: c.name })}>Rename</Button>
                        <Button
                          key="toggle"
                          size="sm"
                          type="button"
                          variant="secondary"
                          isLoading={busy === c.id}
                          disabled={!!busy}
                          aria-label={`Turn ${c.active ? 'off' : 'on'} ${c.name}`}
                          onClick={() => run(c.id, () => api.post(`${base}/${c.id}/${c.active ? 'deactivate' : 'activate'}`))}
                        >
                          {c.active ? 'Turn off' : 'Turn on'}
                        </Button>
                      </>
                    )}
                  </div>
                </Td>
              </tr>
            ))}
          </Table>
        )}
      </div>
    </Panel>
  );
};
