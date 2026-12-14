import axios from 'axios';
import api from './api';
import { saveBlob } from './dues';

/** Downloads a file the API produces (XLSX or PDF) and saves it. The token never goes in a URL. */
export const downloadFile = async (path: string, fileName: string, params?: Record<string, string | undefined>) => {
  const clean = params ? Object.fromEntries(Object.entries(params).filter(([, v]) => v)) : undefined;
  const res = await api.get<Blob>(path, { params: clean, responseType: 'blob' });
  saveBlob(res.data, fileName);
};

/** PUTs a file to a presigned S3 URL. Plain axios: S3 must not get our Authorization header. */
export const putPresigned = async (url: string, file: Blob, contentType: string) => {
  await axios.put(url, file, { headers: { 'Content-Type': contentType } });
};

/** Opens a short-lived signed link (attachments, minutes) in a new tab. */
export const openSignedUrl = (url: string) => {
  window.open(url, '_blank', 'noopener,noreferrer');
};
