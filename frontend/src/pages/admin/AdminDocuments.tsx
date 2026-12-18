import React, { useState, useEffect } from 'react';
import api from '../../services/api';
import { useAuth } from '../../contexts/AuthContext';
import { canManageCommunity } from '../../services/permissions';
import { uploadFileToS3 } from '../../services/s3Service';
import { apiMessage } from '../../services/errors';

interface Document {
  id: string;
  title: string;
  category: string;
  s3Key: string;
  uploadedAt: string;
  sizeBytes: number;
}

export const AdminDocuments = () => {
  const { role } = useAuth();
  const canUpload = canManageCommunity(role);
  const [documents, setDocuments] = useState<Document[]>([]);
  const [loading, setLoading] = useState(true);
  
  // Upload State
  const [file, setFile] = useState<File | null>(null);
  const [title, setTitle] = useState('');
  const [category, setCategory] = useState('POLICY');
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState('');

  const fetchDocuments = async () => {
    try {
      const response = await api.get('/operations/documents');
      setDocuments(response.data);
    } catch (error) {
      console.error('Failed to fetch documents', error);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchDocuments();
  }, []);

  const handleUpload = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!file || !title) return;

    setUploading(true);
    setUploadError('');
    try {
      // 1. Upload to S3 (server generates s3Key)
      const s3Key = await uploadFileToS3(file);

      // 2. Save metadata to backend
      await api.post('/operations/documents', {
        title,
        category,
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
    <div className="space-y-6 max-w-6xl mx-auto p-4 sm:p-6 lg:p-8">
      <div className="flex justify-between items-center">
        <div>
          <h1 className="text-3xl font-extrabold text-[var(--color-neutral-900)] tracking-tight">Documents</h1>
          <p className="mt-2 text-sm text-[var(--color-neutral-600)]">Manage society documents</p>
        </div>
      </div>

      {canUpload && <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] p-6 mb-8">
        <h2 className="text-lg font-medium text-[var(--color-neutral-900)] mb-4">Upload Document</h2>
        {uploadError && (
          <div role="alert" className="mb-4 p-3 bg-red-50 text-red-700 text-sm rounded-lg border border-red-200">{uploadError}</div>
        )}
        <form onSubmit={handleUpload} className="flex gap-4 items-end">
          <div className="flex-1">
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Title</label>
            <input 
              type="text" 
              required
              value={title}
              onChange={e => setTitle(e.target.value)}
              className="w-full rounded-md border border-[var(--color-neutral-300)] px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-[var(--color-primary-500)]"
            />
          </div>
          <div className="w-48">
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">Category</label>
            <select 
              value={category}
              onChange={e => setCategory(e.target.value)}
              className="w-full rounded-md border border-[var(--color-neutral-300)] px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-[var(--color-primary-500)]"
            >
              <option value="POLICY">Policy</option>
              <option value="FINANCIAL">Financial</option>
              <option value="MINUTES">Meeting Minutes</option>
              <option value="OTHER">Other</option>
            </select>
          </div>
          <div className="flex-1">
            <label className="block text-sm font-medium text-[var(--color-neutral-700)] mb-1">File</label>
            <input 
              type="file" 
              required
              onChange={e => setFile(e.target.files ? e.target.files[0] : null)}
              className="w-full text-sm"
            />
          </div>
          <button 
            type="submit" 
            disabled={uploading || !file || !title}
            className="bg-[var(--color-primary-600)] text-white px-4 py-2 rounded-md font-medium text-sm hover:bg-[var(--color-primary-700)] disabled:opacity-50"
          >
            {uploading ? 'Uploading...' : 'Upload'}
          </button>
        </form>
      </div>}

      <div className="bg-white rounded-xl shadow-sm border border-[var(--color-neutral-200)] overflow-hidden">
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-[var(--color-neutral-200)]">
            <thead className="bg-[var(--color-neutral-50)]">
              <tr>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Title</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Category</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Date</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Size</th>
                <th className="px-6 py-3 text-left text-xs font-medium text-[var(--color-neutral-500)] uppercase tracking-wider">Action</th>
              </tr>
            </thead>
            <tbody className="bg-white divide-y divide-[var(--color-neutral-200)]">
              {documents.map((d) => (
                <tr key={d.id}>
                  <td className="px-6 py-4 whitespace-nowrap text-sm font-medium text-[var(--color-neutral-900)]">{d.title}</td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-[var(--color-neutral-500)]">{d.category}</td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-[var(--color-neutral-500)]">
                    {new Date(d.uploadedAt).toLocaleDateString()}
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm text-[var(--color-neutral-500)]">
                    {(d.sizeBytes / 1024).toFixed(1)} KB
                  </td>
                  <td className="px-6 py-4 whitespace-nowrap text-sm font-medium">
                    <button onClick={async () => {
                      const res = await api.get(`/operations/documents/${d.id}/download`);
                      window.open(res.data.url, '_blank');
                    }} className="text-blue-600 hover:text-blue-900">
                      Download
                    </button>
                  </td>
                </tr>
              ))}
              {documents.length === 0 && (
                <tr>
                  <td colSpan={5} className="px-6 py-4 text-center text-sm text-gray-500">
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
