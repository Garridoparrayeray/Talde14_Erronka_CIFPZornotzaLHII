// Abiarazte-gida eta triptikoa HTMLtik PDFra.
// Erabilera (Playwright behar da):  node dokumentazioa/Abiarazte-gida/sortu-pdf.js
const path = require('path');
const { chromium } = require('playwright');

const dir = __dirname;
const erroa = path.resolve(dir, '..', '..');

const lanak = [
  { html: 'gida.html', pdf: path.join(erroa, 'Abiarazte-gida.pdf'), opts: { format: 'A4' } },
  { html: 'triptikoa.html', pdf: path.join(dir, 'Triptikoa.pdf'), opts: { format: 'A4', landscape: true } },
];

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage();
  for (const l of lanak) {
    await page.goto('file://' + path.join(dir, l.html), { waitUntil: 'networkidle' });
    await page.evaluate(() => document.fonts.ready);
    await page.pdf({ path: l.pdf, printBackground: true, preferCSSPageSize: true, ...l.opts });
    console.log('Sortuta:', path.relative(erroa, l.pdf));
  }
  await browser.close();
})();
