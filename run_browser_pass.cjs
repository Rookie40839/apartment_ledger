const puppeteer = require('./frontend/node_modules/puppeteer-core');

const chromePath = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe';
const networkLog = [];

async function runResident() {
  console.log('\n======================================================');
  console.log('=== PART 1: RESIDENT ACCOUNT BROWSER PASS ===');
  console.log('======================================================\n');

  const browser = await puppeteer.launch({
    executablePath: chromePath,
    headless: true,
    args: ['--no-sandbox', '--disable-setuid-sandbox']
  });

  const page = await browser.newPage();
  await page.setViewport({ width: 1280, height: 800 });

  page.on('response', (response) => {
    const url = response.url();
    if (url.includes('/api/')) {
      const entry = {
        actor: 'RESIDENT',
        method: response.request().method(),
        url: url,
        status: response.status()
      };
      networkLog.push(entry);
      console.log(`[RESIDENT] ${entry.method} ${entry.url} -> ${entry.status}`);
    }
  });

  console.log('--- 1.1 Resident Login ---');
  await page.goto('http://localhost:5173/login', { waitUntil: 'networkidle2' });
  await page.type('input[type="email"]', 'resident@apartmentledger.com');
  await page.type('input[type="password"]', 'Resident@123');
  await page.click('button[type="submit"]');
  await new Promise(r => setTimeout(r, 2500));

  console.log('\n--- 1.2 Resident Dashboard ---');
  await page.goto('http://localhost:5173/dashboard', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- 1.3 Resident Dues ---');
  await page.goto('http://localhost:5173/resident/dues', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- 1.4 Resident Community (Notices / Discussions / Meetings) ---');
  await page.goto('http://localhost:5173/resident/community', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));
  
  const tabs = await page.$$('button');
  for (const tab of tabs) {
    const text = await (await tab.getProperty('innerText')).jsonValue();
    if (text.includes('Discussion') || text.includes('Meeting') || text.includes('Notice')) {
      try {
        await tab.click();
        await new Promise(r => setTimeout(r, 1500));
      } catch (e) {}
    }
  }

  try {
    await browser.close();
  } catch (e) {}
}

async function runAdmin() {
  console.log('\n======================================================');
  console.log('=== PART 2: ADMIN ACCOUNT BROWSER PASS ===');
  console.log('======================================================\n');

  const browser = await puppeteer.launch({
    executablePath: chromePath,
    headless: true,
    args: ['--no-sandbox', '--disable-setuid-sandbox']
  });

  const page = await browser.newPage();
  await page.setViewport({ width: 1280, height: 800 });

  page.on('response', (response) => {
    const url = response.url();
    if (url.includes('/api/')) {
      const entry = {
        actor: 'ADMIN',
        method: response.request().method(),
        url: url,
        status: response.status()
      };
      networkLog.push(entry);
      console.log(`[ADMIN] ${entry.method} ${entry.url} -> ${entry.status}`);
    }
  });

  console.log('--- 2.1 Admin Login ---');
  await page.goto('http://localhost:5173/login', { waitUntil: 'networkidle2' });
  await page.type('input[type="email"]', 'admin@apartmentledger.com');
  await page.type('input[type="password"]', 'Admin@123');
  await page.click('button[type="submit"]');
  await new Promise(r => setTimeout(r, 2500));

  console.log('\n--- 2.2 Admin Dashboard ---');
  await page.goto('http://localhost:5173/admin/dashboard', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- 2.3 Admin Reports ---');
  await page.goto('http://localhost:5173/admin/accounting/reports', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- 2.4 Admin Society Ledger ---');
  await page.goto('http://localhost:5173/admin/ledger', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- 2.5 Admin Audit Log ---');
  await page.goto('http://localhost:5173/admin/audit', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- 2.6 Admin Settings ---');
  await page.goto('http://localhost:5173/admin/settings', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- 2.7 Admin Generate Bills ---');
  await page.goto('http://localhost:5173/admin/billing/generate', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  console.log('\n--- 2.8 Admin Record Payment ---');
  await page.goto('http://localhost:5173/admin/accounting/payments/record', { waitUntil: 'networkidle2' });
  await new Promise(r => setTimeout(r, 2000));

  try {
    await browser.close();
  } catch (e) {}
}

(async () => {
  await runResident();
  await runAdmin();

  console.log('\n======================================================');
  console.log('=== RAW NETWORK LOG WITH STATUS PER REQUEST ===');
  console.log('======================================================\n');
  console.log('| # | Actor | Method | URL | Status |');
  console.log('|---|---|---|---|---|');
  networkLog.forEach((e, idx) => {
    console.log(`| ${idx + 1} | ${e.actor} | \`${e.method}\` | \`${e.url}\` | ${e.status} |`);
  });

  const nonV1 = networkLog.filter(e => !e.url.includes('/api/v1/'));
  console.log(`\nRequests not matching /api/v1/: ${nonV1.length}`);
})();
