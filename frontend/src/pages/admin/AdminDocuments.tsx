import React, { useState, useEffect } from 'react';
import { PageHeader } from '../../components/ui/Design';
import api from '../../services/api';
import { useAuth } from '../../contexts/AuthContext';
import { canManageCommunity } from '../../services/permissions';
import { uploadFileToS3 } from '../../services/s3Service';
import { apiMessage } from '../../services/errors';

interface Document {
  id: string;
  title: string;
  categoryId: string;
  s3Key: string;
  uploadedAt: string;
  sizeBytes: number;
}

interface Category {
  id: string;
  name: string;
}

export const AdminDocuments = () => {
  const { role } = useAuth();
  const canUpload = canManageCommunity(role);
  const [documents, setDocuments] = useState<Document[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [loading, setLoading] = useState(true);
  
  // Upload State
  const [file, setFile] = useState<File | null>(null);
  const [title, setTitle] = useState('');
  const [category, setCategory] = useState('');
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState('');
  const [listError, setListError] = useState('');

  const fetchDocuments = async () => {
    try {
      const response = await api.get('/operations/documents');
      setDocuments(response.data);
      setListError('');
    } catch (error) {
      setListError(apiMessage(error, 'Could not load the documents. Reload the page to try again.'));
    } finally {
      setLoading(false);
    }
  };

  const fetchCategories = async () => {
    try {
      const { data } = await api.get<Category[]>('/operations/documents/categories');
      setCategories(data);
      setCategory(data[0]?.id ?? '');
    } catch (error) {
      setUploadError(apiMessage(error, 'Could not load the document categories. Reload the page to try again.'));
    }
  };

  useEffect(() => {
    fetchDocuments();
    fetchCategories();
  }, []);

  const handleUpload = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!file || !title || !category) return;

    setUploading(true);
    setUploadError('');
    try {
      // 1. Upload to S3 (server generates s3Key)
      const s3Key = await uploadFileToS3(file);

      // 2. Save metadata to backend
      await api.post('/operations/documents', {
        title,
        categoryId: category,
        s3Key,
        fileName: file.name,
        mimeType: file.type,
        sizeBytes: file.size
      });
      
      setTitle('');
      setFile(null);
      fetchDocuments();
    } catch (error) {
      setUploadError(apiMessage(error, 'The upload failed. Please try again.'));
    } finally {
      setUploading(false);
    }
  };

  if (loading) return <div>Loading...</div>;

  return (
    <div className="space-y-5">
      <PageHeader eyebrow="Documents · Admin" title="Documents" subtitle="Bylaws, minutes, certificates and agreements for the society." />

      {canUpload && <div className="card al-enter p-5 sm:p-6">
        <h2 className="text-[16px] font-bold mb-4">Upload document</h2>
        {uploadError && (
          <div role="alert" className="mb-4 p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]">{uploadError}</div>
        )}
        <form onSubmit={handleUpload} className="flex gap-4 items-end">
          <div className="flex-1">
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Title</label>
            <input 
              type="text" 
              required
              value={title}
              onChange={e => setTitle(e.target.value)}
              className="w-full rounded-[var(--radius-input)] border border-[var(--color-border)] px-3.5 py-3 text-[15px] text-[var(--color-text)] bg-[var(--color-surface)] focus:outline-none focus:ring-2 focus:ring-[var(--color-action)]"
            />
          </div>
          <div className="w-48">
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">Category</label>
            <select 
              value={category}
              onChange={e => setCategory(e.target.value)}
              className="w-full rounded-[var(--radius-input)] border border-[var(--color-border)] px-3.5 py-3 text-[15px] text-[var(--color-text)] bg-[var(--color-surface)] focus:outline-none focus:ring-2 focus:ring-[var(--color-action)]"
            >
              {categories.map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
            </select>
          </div>
          <div className="flex-1">
            <label className="block text-[12.5px] font-medium text-[var(--color-text-muted)] mb-1.5">File</label>
            <input 
              type="file" 
              required
              onChange={e => setFile(e.target.files ? e.target.files[0] : null)}
              className="w-full text-sm"
            />
          </div>
          <button 
            type="submit" 
            disabled={uploading || !file || !title || !category}
            className="h-11 bg-[var(--color-forest)] text-white px-4 rounded-[var(--radius-button)] font-semibold text-sm hover:bg-[var(--color-ink)] disabled:opacity-50"
          >
            {uploading ? 'Uploading...' : 'Upload'}
          </button>
        </form>
      </div>}

      {listError && (
        <div role="alert" className="p-3 text-sm bg-[var(--color-danger-soft)] text-[var(--color-danger)] border border-[#F2C9C4] rounded-[var(--radius-input)]">{listError}</div>
      )}
      <div className="card al-enter overflow-hidden">
        <div className="overflow-x-auto">
          <table className="min-w-full">
            <thead className="border-b border-[var(--color-neutral-200)]">
              <tr>
                <th className="px-5 py-3 text-left font-mono text-[11px] font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Title</th>
                <th className="px-5 py-3 text-left font-mono text-[11px] font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Category</th>
                <th className="px-5 py-3 text-left font-mono text-[11px] font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Date</th>
                <th className="px-5 py-3 text-left font-mono text-[11px] font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Size</th>
                <th className="px-5 py-3 text-left font-mono text-[11px] font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--color-neutral-100)]">
              {documents.map((d) => (
                <tr key={d.id}>
                  <td className="px-5 py-3.5 whitespace-nowrap text-sm font-semibold text-[var(--color-text)]">{d.title}</td>
                  <td className="px-5 py-3.5 whitespace-nowrap text-sm text-[var(--color-text-muted)]">{categories.find(c => c.id === d.categoryId)?.name ?? '-'}</td>
                  <td className="px-5 py-3.5 whitespace-nowrap text-sm text-[var(--color-text-muted)]">
                    {new Date(d.uploadedAt).toLocaleDateString()}
                  </td>
                  <td className="px-5 py-3.5 whitespace-nowrap text-sm text-[var(--color-text-muted)]">
                    {(d.sizeBytes / 1024).toFixed(1)} KB
                  </td>
                  <td className="px-5 py-3.5 whitespace-nowrap text-sm font-medium">
                    <button onClick={async () => {
                      try {
                        const res = await api.get(`/operations/documents/${d.id}/download`);
                        window.open(res.data.url, '_blank');
                        setListError('');
                      } catch (error) {
                        setListError(apiMessage(error, 'Could not open the document.'));
                      }
                    }} className="font-semibold text-[var(--color-action)] hover:underline">
                      Download
                    </button>
                  </td>
                </tr>
              ))}
              {documents.length === 0 && !listError && (
                <tr>
                  <td colSpan={5} className="px-6 py-4 text-center text-sm text-[var(--color-text-muted)]">
                    No documents found.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
