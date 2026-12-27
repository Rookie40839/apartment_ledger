import assert from 'node:assert/strict';
import { test } from 'node:test';
import { invoiceFileProblem, invoiceMessage, isMockStorageUrl, openInvoice, saveExpense, STORAGE_OFF } from './invoices.ts';

const pdf = { name: 'bill.pdf', type: 'application/pdf', size: 1000 };
const S3 = 'https://bucket.s3.ap-south-1.amazonaws.com/societies/x/expenses/k/bill.pdf?X-Amz-Signature=1';

const recorder = (url = S3, failPut = false) => {
  const calls: string[] = [];
  return {
    calls,
    deps: {
      uploadUrl: async (f: typeof pdf) => { calls.push(`upload-url ${f.name} ${f.type} ${f.size}`); return { url, s3Key: 'societies/x/expenses/k/bill.pdf' }; },
      put: async (u: string) => { calls.push(`put ${u === url}`); if (failPut) throw new Error('Network Error'); },
      post: async (e: object) => { calls.push(`post ${JSON.stringify(e)}`); },
    },
  };
};

test('the three calls go in order, and the expense carries the key', async () => {
  const r = recorder();
  await saveExpense(r.deps, { amountPaise: 150000 }, pdf);
  assert.deepEqual(r.calls, [
    'upload-url bill.pdf application/pdf 1000',
    'put true',
    'post {"amountPaise":150000,"invoiceS3Key":"societies/x/expenses/k/bill.pdf"}',
  ]);
});

test('without a file the expense is saved alone', async () => {
  const r = recorder();
  await saveExpense(r.deps, { amountPaise: 1 }, null);
  assert.deepEqual(r.calls, ['post {"amountPaise":1}']);
});

test('a file that is too large or of the wrong kind never reaches the server', async () => {
  for (const file of [{ ...pdf, size: 5 * 1024 * 1024 + 1 }, { ...pdf, type: 'application/zip' }, { ...pdf, size: 0 }]) {
    const r = recorder();
    await assert.rejects(saveExpense(r.deps, {}, file), (e: Error) => !!invoiceFileProblem(file) && e.message === invoiceFileProblem(file));
    assert.deepEqual(r.calls, []);
  }
  assert.equal(invoiceFileProblem({ type: 'IMAGE/JPEG', size: 5 * 1024 * 1024 }), null);
});

test('a failed upload saves no expense', async () => {
  const r = recorder(S3, true);
  await assert.rejects(saveExpense(r.deps, {}, pdf), /Network Error/);
  assert.equal(r.calls.some((c) => c.startsWith('post')), false);
});

test('without S3 the page says so instead of uploading to nowhere', async () => {
  const r = recorder('http://localhost:8080/mock-s3-upload/societies/x/k');
  await assert.rejects(saveExpense(r.deps, {}, pdf), new Error(STORAGE_OFF));
  assert.deepEqual(r.calls, ['upload-url bill.pdf application/pdf 1000']);
  assert.equal(isMockStorageUrl(S3), false);
});

test('download opens the signed link, but not a mock one', async () => {
  const opened: string[] = [];
  await openInvoice({ downloadUrl: async () => S3, open: (u) => opened.push(u) }, 'e1');
  assert.deepEqual(opened, [S3]);
  await assert.rejects(openInvoice({ downloadUrl: async () => 'http://localhost:8080/mock-s3-download/k', open: (u) => opened.push(u) }, 'e1'),
    new Error(STORAGE_OFF));
  assert.equal(opened.length, 1);
});

test('the person reads why an invoice was not uploaded, but never a raw network error', async () => {
  const { deps } = recorder('http://localhost:8080/mock-s3-upload/key');
  const off = await saveExpense(deps, {}, pdf).catch((e: unknown) => e);
  assert.equal(invoiceMessage(off, 'fallback'), STORAGE_OFF);
  assert.equal(invoiceMessage(new Error('Network Error'), 'fallback'), 'fallback');
});
