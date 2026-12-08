const puppeteer = require('./frontend/node_modules/puppeteer-core');

(async () => {
  const browser = await puppeteer.launch({
    executablePath: 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
    headless: true,
    args: ['--no-sandbox', '--disable-setuid-sandbox']
  });
  const page = await browser.newPage();
  page.on('response', r => {
    if (r.url().includes('/api/')) console.log('[ADMIN]', r.request().method(), r.url(), r.status());
  });
  console.log('Navigating to login...');
  await page.goto('http://localhost:5173/login', { waitUntil: 'networkidle2' });
  await page.waitForSelector('input[type="email"]');
  await page.type('input[type="email"]', 'admin@apartmentledger.com');
  await page.type('input[type="password"]', 'Admin@123');
  console.log('Submitting...');
  await page.click('button[type="submit"]');
  await new Promise(r => setTimeout(r, 3000));
  console.log('Current URL:', page.url());

  console.log('\n--- Admin Reports ---');
  await page.goto('http://localhost:5173/admin/accounting/reports', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- Admin Society Ledger ---');
  await page.goto('http://localhost:5173/admin/ledger', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- Admin Audit Log ---');
  await page.goto('http://localhost:5173/admin/audit', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- Admin Settings ---');
  await page.goto('http://localhost:5173/admin/settings', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- Admin Generate Bills ---');
  await page.goto('http://localhost:5173/admin/billing/generate', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- Admin Record Payment ---');
  await page.goto('http://localhost:5173/admin/accounting/payments/record', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  try {
    await browser.close();
  } catch (e) {}
})();
