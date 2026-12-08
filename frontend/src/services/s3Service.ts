import axios from 'axios';
import api from './api';

export const uploadFileToS3 = async (file: File): Promise<string> => {
  try {
    // 1. Get pre-signed URL and server-generated S3 key from backend
    const response = await api.get('/operations/documents/upload-url', {
      params: {
        fileName: file.name,
        contentType: file.type,
        sizeBytes: file.size,
      },
    });

    const { url: preSignedUrl, s3Key } = response.data;

    // 2. Upload file directly to S3 using the pre-signed URL
    await axios.put(preSignedUrl, file, {
      headers: {
        'Content-Type': file.type,
      },
    });

    return s3Key;
  } catch (error) {
    console.error('Failed to upload file to S3', error);
    throw error;
  }
};
