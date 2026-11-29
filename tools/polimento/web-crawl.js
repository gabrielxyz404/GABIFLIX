// Auditoria do site (celular e Mac) com Chromium: percorre as telas principais em vários tamanhos e mede o que importa.
// Por tela: erros da consola, pedidos que falharam, rolagem para o lado, imagens quebradas ou ampliadas demais (borradas), alvos de toque pequenos,
// texto em inglês, tempos de carga e memória. Fotos de cada tela.
// Uso: BASE=http://localhost:8099/index.html OUT=out LABEL=antes|depois [PROFILES=and390,mac1440] [LIVE=1 para internet de verdade] node web-crawl.js
const pw = require('playwright');
const fs = require('fs');
const BASE = process.env.BASE, OUT = process.env.OUT || 'out', LABEL = process.env.LABEL || 'x';
const UA_MAC = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15 GabiFlixApp/mac/1.0';
const UA_AND = 'Mozilla/5.0 (Linux; Android 14; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36 GabiFlixApp/android/1.0';
const PROFILES = {
  mac1440: { w: 1440, h: 900, mac: 1, dsf: 2 }, mac1024: { w: 1024, h: 768, mac: 1, dsf: 2 }, mac1920: { w: 1920, h: 1080, mac: 1, dsf: 1 }, mac860: { w: 860, h: 560, mac: 1, dsf: 2 },
  and360: { w: 360, h: 740, dsf: 3 }, and390: { w: 390, h: 844, dsf: 3 }, and412: { w: 412, h: 915, dsf: 3.5 }, tab800: { w: 800, h: 1280, dsf: 2 }, land915: { w: 915, h: 412, dsf: 3 }
};
const sleep = ms => new Promise(r => setTimeout(r, ms));
fs.mkdirSync(OUT, { recursive: true });
const lines = [];
const log = (...a) => { const l = a.join(' '); console.log(l); lines.push(l); };
const EN = /\b(the|your|you|please|failed|not found|no results|loading|settings|add to|remove|enter|choose|search|watch|continue|library|discover|profile|account|download|streaming|error)\b/i;

async function fakeUser(ctx, page) {
  const iso = d => new Date(Date.now() - d * 86400000).toISOString();
  const it = (id, name, type, day, vid) => ({ _id: id, name, type, poster: 'https://images.metahub.space/poster/small/' + id + '/img', posterShape: 'poster', removed: false, temp: false, _ctime: iso(day + 1), _mtime: iso(day),
    state: { lastWatched: iso(day), timeWatched: 3600000, timeOffset: 3600000, overallTimeWatched: 3600000, timesWatched: 0, flaggedWatched: 0, duration: 10140000, video_id: vid || id, watched: null, noNotif: false },
    behaviorHints: { defaultVideoId: type === 'movie' ? id : null, featuredVideoId: null, hasScheduledVideos: false } });
  const items = [it('tt0816692', 'Interstellar', 'movie', 1), it('tt0944947', 'Game of Thrones', 'series', 2, 'tt0944947:2:5'), it('tt1375666', 'Inception', 'movie', 5)];
  const user = { _id: 'fake-user-1', email: 'tester@example.com', fbId: null, avatar: null, gdpr_consent: { tos: true, privacy: true, marketing: false, from: 'web' }, premium_expire: null, trakt: null, lastModified: iso(0), dateRegistered: iso(30), anonymousUser: false };
  let guestAddons = [];
  await ctx.route('https://api.strem.io/api/**', async route => {
    const req = route.request();
    const cors = { 'access-control-allow-origin': '*', 'access-control-allow-headers': '*', 'access-control-allow-methods': 'POST,GET,OPTIONS' };
    if (req.method() === 'OPTIONS') return route.fulfill({ status: 204, headers: cors });
    const name = req.url().split('/api/')[1].split('?')[0];
    let result = {};
    if (name === 'getUser') result = user;
    else if (name === 'addonCollectionGet') result = { addons: guestAddons, lastModified: iso(0) };
    else if (name === 'datastoreGet') result = items;
    else if (name === 'datastoreMeta') result = items.map(i => [i._id, i._mtime]);
    else if (name === 'login' || name === 'register') result = { authKey: 'fake-auth-key', user };
    else result = { success: true };
    route.fulfill({ status: 200, headers: Object.assign({ 'content-type': 'application/json' }, cors), body: JSON.stringify({ result }) });
  });
  await page.goto(BASE, { waitUntil: 'load' }); await sleep(7000);
  guestAddons = await page.evaluate(() => JSON.parse(localStorage.getItem('profile')).addons);
  await page.evaluate(([user, items]) => {
    const prof = JSON.parse(localStorage.getItem('profile'));
    prof.auth = { key: 'fake-auth-key', user };
    localStorage.setItem('profile', JSON.stringify(prof));
    const m = {}; items.forEach(i => m[i._id] = i);
    localStorage.setItem('library', JSON.stringify({ uid: user._id, items: m }));
    localStorage.setItem('library_recent', JSON.stringify({ uid: user._id, items: m }));
  }, [user, items]);
}

// o que medir em cada tela
async function inspect(page, P) {
  return page.evaluate(([phone, dsf]) => {
    const out = {};
    const de = document.documentElement;
    out.hOverflow = de.scrollWidth > innerWidth + 1 ? de.scrollWidth + ' > ' + innerWidth : '';
    // imagens visíveis: quebradas e ampliadas (pixeis do ecrã por pixel da imagem)
    const imgs = [...document.querySelectorAll('img')].filter(i => { const r = i.getBoundingClientRect(); return r.width > 40 && r.height > 40 && r.bottom > 0 && r.top < innerHeight && getComputedStyle(i).visibility !== 'hidden' && getComputedStyle(i).opacity !== '0'; });
    out.imgs = imgs.length;
    out.broken = imgs.filter(i => i.complete && i.naturalWidth === 0).map(i => i.src.slice(-60));
    out.blurry = imgs.filter(i => i.naturalWidth > 0).map(i => {
      const r = i.getBoundingClientRect(); const s = getComputedStyle(i);
      let w = r.width, h = r.height;
      if (s.objectFit === 'cover') { const k = Math.max(r.width / i.naturalWidth, r.height / i.naturalHeight); w = i.naturalWidth * k; h = i.naturalHeight * k; }
      return { src: i.src.slice(-50), nat: i.naturalWidth + 'x' + i.naturalHeight, show: Math.round(w * dsf) + 'x' + Math.round(h * dsf), up: +(Math.max(w * dsf / i.naturalWidth, h * dsf / i.naturalHeight)).toFixed(2) };
    }).filter(x => x.up > 1.5).slice(0, 6);
    if (phone) {
      out.smallTargets = [...document.querySelectorAll('button, a[href], [role="button"], input')].filter(b => { const r = b.getBoundingClientRect(); return r.width > 0 && r.height > 0 && r.bottom > 0 && r.top < innerHeight && (r.width < 32 || r.height < 32); })
        .map(b => (b.getAttribute('aria-label') || b.textContent || b.className || b.tagName).toString().trim().slice(0, 25) + ' ' + Math.round(b.getBoundingClientRect().width) + 'x' + Math.round(b.getBoundingClientRect().height)).slice(0, 6);
    }
    const txt = (document.body.innerText || '');
    out.english = [...new Set(txt.split('\n').map(l => l.trim()).filter(l => l.length > 3 && l.length < 140 && EN_RE.test(l)))].slice(0, 8);
    out.nodes = document.getElementsByTagName('*').length;
    out.heapMB = performance.memory ? Math.round(performance.memory.usedJSHeapSize / 1048576) : 0;
    return out;
  }, [!P.mac, P.dsf || 1]).catch(e => ({ err: String(e).slice(0, 100) }));
}

async function run(name, P, browser) {
  const tag = `${LABEL}-${name}`;
  const ctx = await browser.newContext({ viewport: { width: P.w, height: P.h }, userAgent: P.mac ? UA_MAC : UA_AND, deviceScaleFactor: P.dsf || 1, isMobile: !P.mac, hasTouch: !P.mac, locale: 'pt-PT' });
  await ctx.addInitScript(([src]) => { window.GabiFlixNative = { playSession() {}, version() { return 4; } }; window.EN_RE = new RegExp(src, 'i'); window.__lcp = 0; try { new PerformanceObserver(l => { for (const e of l.getEntries()) window.__lcp = e.startTime; }).observe({ type: 'largest-contentful-paint', buffered: true }); } catch (e) {} window.__long = 0; try { new PerformanceObserver(l => { for (const e of l.getEntries()) window.__long += e.duration; }).observe({ type: 'longtask', buffered: true }); } catch (e) {} }, [EN.source]);
  const page = await ctx.newPage();
  const errs = [], bad = [];
  let bytes = 0;
  page.on('pageerror', e => errs.push('pageerror: ' + String(e).slice(0, 160)));
  page.on('console', m => { if (m.type() === 'error' && !/Failed to load resource|net::ERR|cast/i.test(m.text())) errs.push('console: ' + m.text().slice(0, 160)); });
  page.on('response', async r => { try { const s = r.status(); const u = r.url(); if (s >= 400 && !/strem\.io|google|gstatic/.test(u)) bad.push(s + ' ' + u.slice(0, 110)); const l = +r.headers()['content-length'] || 0; bytes += l; } catch (e) {} });
  await fakeUser(ctx, page);
  const t0 = Date.now();
  await page.goto(BASE, { waitUntil: 'load' });
  await page.waitForSelector('[data-service]', { timeout: 30000 }).catch(() => log(tag, 'SEM cartões de serviço'));
  const tLoad = Date.now() - t0;
  await sleep(5000);
  const perf = await page.evaluate(() => ({ lcp: Math.round(window.__lcp), long: Math.round(window.__long), dcl: Math.round(performance.timing.domContentLoadedEventEnd - performance.timing.navigationStart) }));
  log(tag, 'abertura: serviços visíveis em', tLoad, 'ms; LCP', perf.lcp, 'ms; tarefas longas', perf.long, 'ms; DCL', perf.dcl, 'ms; bytes ~', Math.round(bytes / 1024), 'KB');
  const routes = [
    ['inicio', null],
    ['catalogo-netflix', async () => { await page.evaluate(() => document.querySelector('[data-service="netflix"]').click()); await sleep(4000); }],
    ['catalogo-filmes', async () => { await page.evaluate(() => { const t = [...document.querySelectorAll('.gf-tab, [class*="gf-tab"]')].find(x => /Filmes/.test(x.textContent)); if (t) t.click(); }); await sleep(4000); }],
    ['filme', async () => { await page.evaluate(() => { location.hash = '#/detail/movie/tt0816692'; }); await sleep(8000); }],
    ['serie', async () => { await page.evaluate(() => { location.hash = '#/detail/series/tt0944947'; }); await sleep(8000); }],
    ['pesquisa-en', async () => { await page.evaluate(() => { location.hash = '#/search?search=matrix'; }); await sleep(8000); }],
    ['pesquisa-pt', async () => { await page.evaluate(() => { location.hash = '#/search?search=homem aranha'; }); await sleep(8000); }],
    ['mais-tarde', async () => { await page.evaluate(() => { location.hash = '#/library'; }); await sleep(4000); }],
    ['configuracoes', async () => { await page.evaluate(() => { location.hash = '#/settings'; }); await sleep(4000); }],
    ['addons', async () => { await page.evaluate(() => { location.hash = '#/addons'; }); await sleep(4000); }],
    ['calendario', async () => { await page.evaluate(() => { location.hash = '#/calendar'; }); await sleep(3000); }],
    ['descobrir', async () => { await page.evaluate(() => { location.hash = '#/discover'; }); await sleep(5000); }]
  ];
  for (const [rn, fn] of routes) {
    try {
      if (rn === 'catalogo-netflix' || rn === 'inicio') { await page.evaluate(() => { location.hash = '#/'; }); await sleep(1500); }
      if (fn) await fn();
      const r = await inspect(page, P);
      const lang = await page.evaluate(() => (document.body.innerText.match(/^(Home|Início)$/mi) || [''])[0]);
      log(tag, rn, JSON.stringify(Object.assign({ nav: lang }, r)).slice(0, 900));
      await page.screenshot({ path: `${OUT}/${tag}-${rn}.png` });
    } catch (e) { log(tag, rn, 'FALHOU', String(e).slice(0, 120)); }
  }
  log(tag, 'erros da consola:', errs.length, JSON.stringify([...new Set(errs)].slice(0, 6)));
  log(tag, 'respostas 4xx/5xx:', bad.length, JSON.stringify([...new Set(bad)].slice(0, 8)));
  await ctx.close();
}
(async () => {
  const browser = await pw.chromium.launch();
  const only = (process.env.PROFILES || '').split(',').filter(Boolean);
  for (const n of Object.keys(PROFILES)) { if (only.length && only.indexOf(n) < 0) continue; try { await run(n, PROFILES[n], browser); } catch (e) { log(LABEL, n, 'FALHOU', e.message.slice(0, 200)); } }
  await browser.close();
  fs.writeFileSync(`${OUT}/${LABEL}-crawl.txt`, lines.join('\n'));
})();
