// Rastreio do site sem Stremio visível: abre todas as rotas no telemóvel e no Mac (e num navegador comum), com visitante e com conta simulada,
// e confere: 0 erros na consola, nenhum ficheiro do próprio site em falta, nenhuma ligação VISÍVEL para domínios do Stremio, nenhum texto
// visível com "Stremio", nada pedido a yt.strem.io / baby-beamup / cast_sender, o trailer a abrir o iframe youtube-nocookie.com, e a Início a
// aguentar a falta dos ficheiros data/*.json.
// Uso: BASE=http://localhost:8099/index.html OUT=/tmp/out [MOCK=1] [PROFILES=phone,mac,web] [MODES=guest,user] node tools/sem-stremio-test/crawl.js
// MOCK=1 simula a rede do Stremio (conta, Cinemeta, imagens): serve para correr sem internet. No CI corre com a rede real.
const pw = require('playwright');
const fs = require('fs');
const BASE = process.env.BASE || 'http://localhost:8099/index.html';
const OUT = process.env.OUT || 'out';
const MOCK = process.env.MOCK === '1';
const TAG = process.env.TAG || 'run';
const ENGINE = process.env.ENGINE || 'chromium';
const CHROME = process.env.CHROME_PATH || '';
const ONLY = (process.env.PROFILES || '').split(',').filter(Boolean);
const MODES = (process.env.MODES === undefined ? 'guest,user' : process.env.MODES).split(',').filter(Boolean);
const sleep = ms => new Promise(r => setTimeout(r, ms));

const UA_MAC = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15 GabiFlixApp/mac/1.0';
const UA_AND = 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36 GabiFlixApp/android/1.0';
const PROFILES = {
  phone: { w: 390, h: 844, ua: UA_AND, mobile: true, app: true },
  mac: { w: 1440, h: 900, ua: UA_MAC, app: true },
  web: { w: 1280, h: 800, ua: null } // navegador comum (sem a ponte do app): é aqui que o Chromecast deixaria de aparecer
};
const ROUTES = ['#/', '#/discover', '#/library', '#/calendar', '#/continuewatching', '#/search', '#/search?search=matrix', '#/settings', '#/addons', '#/intro',
  '#/detail/movie/tt0816692', '#/detail/series/tt0944947'];
const MOVIE = 'tt0816692';
const TRAILER_IDS = ['tt1375666', 'tt0133093', 'tt0468569', 'tt0111161', 'tt0816692'];

// hosts que podem aparecer: o que resta do Stremio (conta/biblioteca, Cinemeta, OpenSubtitles, imagens metahub) e os pedidos feitos pelo motor (wasm) que a fase 1 não toca
const HOST_CORE = /^(likes\.stremio\.com|link\.stremio\.com|cinemeta-catalogs\.strem\.io|watchhub\.strem\.io|v3-channels\.strem\.io|api\.strem\.io|v3-cinemeta\.strem\.io|opensubtitles-v3\.strem\.io|images\.metahub\.space)$/;
const HOST_BAD = /^(www\.)?stremio\.com$|stremio\.zendesk\.com$|baby-beamup\.club$|^yt\.strem\.io$|^(alpha\d*|web)\.stremio\.com$|^www\.strem\.io$/;
// pedidos ao Chromecast do Google (cast_sender) já não podem existir
const URL_BAD = /cast_sender|gstatic\.com\/cv\//;

// ---------- dentro da página ----------
const SCAN = () => {
  const BAD_HOST = /(^|\.)(stremio\.com|strem\.io|stremio\.zendesk\.com|stremio\.org|baby-beamup\.club)$/i;
  const isBad = u => {
    if (/^(stremio|webcal):/i.test(u)) return true;
    try { const x = new URL(u, location.href); return /^(https?|webcal):$/.test(x.protocol) && x.origin !== location.origin && (BAD_HOST.test(x.hostname) || /github\.com\/stremio/i.test(x.href)); } catch (e) { return false; }
  };
  const visible = e => {
    try { if (!e.checkVisibility({ checkOpacity: true, checkVisibilityCSS: true })) return false; } catch (x) { /* navegador sem checkVisibility */ }
    const r = e.getBoundingClientRect();
    if (r.width <= 0 || r.height <= 0) return false;
    for (let p = e; p && p !== document.documentElement; p = p.parentElement) {
      const cs = getComputedStyle(p);
      if (cs.display === 'none' || cs.visibility === 'hidden') return false;
    }
    return true;
  };
  const out = { badLinks: [], hiddenBadLinks: [], badAttrs: [], text: [], trakt: [], iframes: [], castBtn: 0, userPanel: 0 };
  document.querySelectorAll('a[href], [data-href], iframe[src], form[action], link[href]').forEach(e => {
    const u = e.getAttribute('href') || e.getAttribute('data-href') || e.getAttribute('src') || e.getAttribute('action') || '';
    if (e.tagName === 'IFRAME') out.iframes.push(u.slice(0, 140));
    if (!isBad(u)) return;
    (visible(e) ? out.badLinks : out.hiddenBadLinks).push(e.tagName.toLowerCase() + ' ' + u.slice(0, 140) + ' "' + (e.textContent || '').trim().slice(0, 40) + '"');
  });
  document.querySelectorAll('[title],[aria-label],[placeholder],[alt]').forEach(e => {
    if (!visible(e)) return;
    ['title', 'aria-label', 'placeholder', 'alt'].forEach(a => { const v = e.getAttribute(a) || ''; if (/stremio|strem\.io|zendesk/i.test(v)) out.badAttrs.push(a + '=' + v.slice(0, 80)); });
  });
  const txt = document.body.innerText || '';
  txt.split('\n').forEach(l => { if (/stremio|strem\.io|zendesk/i.test(l)) out.text.push(l.trim().slice(0, 100)); if (/trakt/i.test(l)) out.trakt.push(l.trim().slice(0, 100)); });
  if (/painel do utilizador|user panel|painel do usuário/i.test(txt)) out.userPanel = 1;
  out.castBtn = [...document.querySelectorAll('google-cast-launcher, [class*="cast-button"], [class*="cast-icon"]')].filter(visible).length;
  return out;
};

async function newCtx(browser, P, extra = {}) {
  const ctx = await browser.newContext(Object.assign({
    viewport: { width: P.w, height: P.h }, userAgent: P.ua || undefined, deviceScaleFactor: P.mobile ? 2 : 1, isMobile: !!P.mobile, hasTouch: !!P.mobile, locale: 'pt-PT'
  }, extra));
  if (P.app) await ctx.addInitScript(() => {
    window.__native = [];
    window.GabiFlixNative = { playSession: function () { window.__native.push([].slice.call(arguments)); }, version: function () { return 4; } };
  });
  return ctx;
}

// ---------- rede simulada ----------
const iso = d => new Date(Date.now() - d * 86400000).toISOString();
const ITEMS = [['tt0816692', 'Interstellar', 'movie'], ['tt0944947', 'Game of Thrones', 'series'], ['tt0133093', 'The Matrix', 'movie']];
const FAKE_USER = { _id: 'fake-user-1', email: 'tester@example.com', fbId: null, avatar: null, gdpr_consent: { tos: true, privacy: true, marketing: false, from: 'web' }, premium_expire: null, trakt: null, lastModified: iso(0), dateRegistered: iso(30), anonymousUser: false };
const libItem = (id, name, type, d) => ({ _id: id, name, type, poster: 'https://images.metahub.space/poster/small/' + id + '/img', posterShape: 'poster', removed: false, temp: false, _ctime: iso(d + 1), _mtime: iso(d),
  state: { lastWatched: iso(d), timeWatched: 3600000, timeOffset: 3600000, overallTimeWatched: 3600000, timesWatched: 0, flaggedWatched: 0, duration: 10140000, video_id: id, watched: null }, behaviorHints: { defaultVideoId: type === 'movie' ? id : null, featuredVideoId: null, hasScheduledVideos: type === 'series' } });

async function routeApi(ctx, state) {
  await ctx.route('https://api.strem.io/api/**', async route => {
    const req = route.request();
    const cors = { 'access-control-allow-origin': '*', 'access-control-allow-headers': '*', 'access-control-allow-methods': 'POST,GET,OPTIONS' };
    if (req.method() === 'OPTIONS') return route.fulfill({ status: 204, headers: cors });
    const name = req.url().split('/api/')[1].split('?')[0];
    let result = {};
    const items = state.user ? ITEMS.map((x, i) => libItem(x[0], x[1], x[2], i + 1)) : [];
    if (name === 'getUser') result = state.user ? FAKE_USER : null;
    else if (name === 'addonCollectionGet') result = { addons: state.addons || [], lastModified: iso(0) };
    else if (name === 'datastoreGet') result = items;
    else if (name === 'datastoreMeta') result = items.map(i => [i._id, i._mtime]);
    else if (name === 'login' || name === 'register') result = { authKey: 'fake-auth-key', user: FAKE_USER };
    else result = { success: true };
    route.fulfill({ status: 200, headers: Object.assign({ 'content-type': 'application/json' }, cors), body: JSON.stringify({ result }) });
  });
}
async function routeResto(ctx) {
  await ctx.route(/^https?:\/\/(?!localhost|127\.0\.0\.1)/, route => route.abort());
}
async function routeCinemeta(ctx) {
  const cors = { 'access-control-allow-origin': '*', 'access-control-allow-headers': '*' };
  const json = (route, o) => route.fulfill({ status: 200, headers: Object.assign({ 'content-type': 'application/json' }, cors), body: JSON.stringify(o) });
  const meta = (id, name, type) => ({ id, type, name, poster: 'https://images.metahub.space/poster/medium/' + id + '/img', background: 'https://images.metahub.space/background/medium/' + id + '/img',
    description: 'Descrição de teste.', releaseInfo: '2014', imdbRating: '8.7', runtime: '169 min', genres: ['Sci-Fi'], cast: ['Ator A', 'Ator B'], director: ['Realizador'],
    links: [{ name: '8.7', category: 'imdb', url: 'https://imdb.com/title/' + id + '/' }, { name: 'Sci-Fi', category: 'Genres', url: 'stremio:///discover/https%3A%2F%2Fv3-cinemeta.strem.io%2Fmanifest.json/' + type + '/top?genre=Sci-Fi' },
      { name: 'Ator A', category: 'Cast', url: 'stremio:///search?search=Ator%20A' }],
    trailers: [{ source: 'zSWdZVtXT7E', type: 'Trailer' }], trailerStreams: [{ title: name, ytId: 'zSWdZVtXT7E' }],
    videos: type === 'series' ? [{ id: id + ':1:1', season: 1, episode: 1, title: 'Episódio 1', released: '2011-04-17T00:00:00.000Z' }] : [] });
  await ctx.route('https://v3-cinemeta.strem.io/**', route => {
    const u = route.request().url();
    if (route.request().method() === 'OPTIONS') return route.fulfill({ status: 204, headers: Object.assign({ 'access-control-allow-methods': '*' }, cors) });
    if (/manifest\.json/.test(u)) return json(route, { id: 'com.linvo.cinemeta', version: '3.0.0', name: 'Cinemeta', description: 'x', resources: ['catalog', 'meta'], types: ['movie', 'series'], idPrefixes: ['tt'],
      catalogs: [{ type: 'movie', id: 'top', name: 'Populares', extra: [{ name: 'genre', options: ['Sci-Fi'] }, { name: 'skip' }, { name: 'search' }] }, { type: 'series', id: 'top', name: 'Populares', extra: [{ name: 'genre' }, { name: 'skip' }, { name: 'search' }] }] });
    let m = u.match(/\/meta\/(movie|series)\/([^/.]+)/);
    if (m) { const it = ITEMS.filter(x => x[0] === m[2])[0] || [m[2], 'Título de teste', m[1]]; return json(route, { meta: meta(it[0], it[1], m[1]) }); }
    m = u.match(/\/catalog\/(movie|series)\//);
    if (m) return json(route, { metas: ITEMS.filter(x => x[2] === m[1]).map(x => meta(x[0], x[1], x[2])) });
    return json(route, {});
  });
  await ctx.route(/https:\/\/(opensubtitles-v3\.strem\.io|images\.metahub\.space|images\.justwatch\.com|www\.youtube\.com|www\.youtube-nocookie\.com|i\.ytimg\.com|s\.ytimg\.com)\//, route => {
    if (/www\.youtube(-nocookie)?\.com\/embed\//.test(route.request().url())) return route.fulfill({ status: 200, contentType: 'text/html', body: '<html><body>yt</body></html>' });
    if (/iframe_api/.test(route.request().url())) return route.fulfill({ status: 200, contentType: 'application/javascript', body: YT_STUB });
    return route.abort();
  });
}
// só no MOCK (sem internet): um YT mínimo que cria o iframe como o verdadeiro faria, com o "host" pedido
const YT_STUB = `(function(){var R=[];window.YT={PlayerState:{ENDED:0,PLAYING:1,PAUSED:2,BUFFERING:3,CUED:5,UNSTARTED:-1},ready:function(f){setTimeout(f,0)},Player:function(el,o){var host=o.host||'https://www.youtube.com';var f=document.createElement('iframe');f.src=host+'/embed/?enablejsapi=1';f.style.cssText='width:100%;height:100%;border:0';el.appendChild(f);var s=this;s.loadVideoById=function(a){f.src=host+'/embed/'+a.videoId+'?enablejsapi=1'};s.cueVideoById=s.loadVideoById;s.getPlayerState=function(){return 3};s.getCurrentTime=function(){return 0};s.getDuration=function(){return 0};s.isMuted=function(){return false};s.getVolume=function(){return 100};s.getPlaybackRate=function(){return 1};s.stopVideo=function(){};s.destroy=function(){};setTimeout(function(){o.events&&o.events.onReady&&o.events.onReady({target:s})},0)}}})();`;

// ---------- uma volta ----------
async function volta(browser, name, P, mode, log) {
  const dir = `${OUT}/${name}`; fs.mkdirSync(dir, { recursive: true });
  const ctx = await newCtx(browser, P);
  const user = mode === 'user';
  const state = { user, addons: [] };
  if (MOCK) await routeResto(ctx); // primeiro: o Playwright dá prioridade às rotas registadas por último
  if (user || MOCK) await routeApi(ctx, state);
  if (MOCK) await routeCinemeta(ctx);
  const page = await ctx.newPage();
  const L = { name, console: [], pageerrors: [], sameOriginFail: [], hosts: {}, hostUrls: {}, thirdFail: {}, embedBlocked: [], ytEmbed: [], routes: {}, problems: [] };
  page.on('console', m => {
    if (m.type() !== 'error') return;
    const t = m.text();
    if (/Failed to load resource/.test(t)) return; // falhas de imagens/pedidos de terceiros ficam em thirdFail (informação); as do próprio site contam em sameOriginFail
    if (/^Unable to post message to https:\/\/www\.youtube/.test(t)) { L.embedBlocked.push('postMessage: ' + t.slice(0, 80)); return; } // aviso do próprio YouTube (WebKit) quando o iframe ainda não carregou
    if (/^Player \{code: (94|100|101|150)/.test(t)) { L.embedBlocked.push(t.slice(0, 90)); return; } // o dono daquele vídeo do YouTube não deixa incorporar: conta-se no teste do trailer
    L.console.push(t.slice(0, 240) + ' @' + (page.url().split('#')[1] || ''));
  });
  page.on('pageerror', e => L.pageerrors.push(String(e).slice(0, 240) + ' @' + (page.url().split('#')[1] || '')));
  page.on('request', r => { if (URL_BAD.test(r.url())) L.problems.push('pedido proibido: ' + r.url().slice(0, 120)); try { const h = new URL(r.url()).hostname; L.hosts[h] = (L.hosts[h] || 0) + 1; (L.hostUrls[h] = L.hostUrls[h] || []).length < 3 && L.hostUrls[h].push(r.url().slice(0, 140) + ' @' + (page.url().split('#')[1] || '')); } catch (e) {} });
  page.on('response', r => { const u = r.url(); if (/^https:\/\/www\.youtube-nocookie\.com\/embed\//.test(u)) L.ytEmbed.push(r.status()); if (r.status() < 400) return; if (u.startsWith(new URL(BASE).origin)) L.sameOriginFail.push(r.status() + ' ' + u.slice(0, 120)); else { try { const h = new URL(u).hostname; (L.thirdFail[h] = L.thirdFail[h] || []).length < 2 && L.thirdFail[h].push(r.status() + ' ' + u.slice(0, 100)); } catch (e) {} } });
  // pedido cancelado (net::ERR_ABORTED, "cancelled" no WebKit, NS_BINDING_ABORTED no Firefox) não é ficheiro em falta: acontece com os scripts que ainda vinham a caminho quando a página muda de sítio
  // (o index.html da raiz passa para ui/ logo ao arrancar). Um ficheiro mesmo em falta responde 404 e fica registado pelo evento 'response' acima.
  page.on('requestfailed', r => { const u = r.url(); const why = (r.failure() && r.failure().errorText) || ''; if (u.startsWith(new URL(BASE).origin) && !/ABORTED|cancel/i.test(why)) L.sameOriginFail.push('FAIL ' + u.slice(0, 120) + ' (' + why + ')'); });

  await page.goto(BASE, { waitUntil: 'load' });
  if (user) {
    await sleep(6000);
    state.addons = await page.evaluate(() => { try { return JSON.parse(localStorage.getItem('profile')).addons || []; } catch (e) { return []; } });
    await page.evaluate(([u, items]) => {
      const prof = JSON.parse(localStorage.getItem('profile'));
      prof.auth = { key: 'fake-auth-key', user: u };
      localStorage.setItem('profile', JSON.stringify(prof));
      const m = {}; items.forEach(i => m[i._id] = i);
      localStorage.setItem('library', JSON.stringify({ uid: u._id, items: m }));
      localStorage.setItem('library_recent', JSON.stringify({ uid: u._id, items: m }));
    }, [FAKE_USER, ITEMS.map((x, i) => libItem(x[0], x[1], x[2], i + 1))]);
    await page.reload({ waitUntil: 'load' });
  }
  await page.waitForSelector('.gf-card, #app > *', { timeout: 30000 }).catch(() => {});
  await sleep(2500);

  const snap = async (id, full) => {
    const f = id.replace(/[^a-z0-9]+/gi, '_');
    await page.screenshot({ path: `${dir}/${f}.png`, fullPage: !!full }).catch(() => {});
    const r = await page.evaluate(SCAN).catch(e => ({ err: String(e) }));
    L.routes[id] = r;
    if (r.err) L.problems.push(id + ': ' + r.err);
    ['badLinks', 'badAttrs', 'text'].forEach(k => (r[k] || []).forEach(x => L.problems.push(`${id}: ${k}: ${x}`)));
    return r;
  };
  for (const h of ROUTES) {
    await page.evaluate(x => { location.hash = x; }, h);
    await sleep(/detail|search=/.test(h) ? 6000 : 3500);
    await snap(h);
    if (h === '#/settings') {
      const t = await page.evaluate(() => document.body.innerText);
      ['Trakt', 'Painel do utilizador', 'Apoio', 'Termos', 'Privacidade'].forEach(w => { if (t.indexOf(w) >= 0) L.problems.push('#/settings mostra "' + w + '"'); });
      await snap('#/settings-full', true);
      L.settingsText = t.slice(0, 1500);
    }
  }
  // menu ☰ (painel do utilizador só aparece com conta)
  await page.evaluate(() => { location.hash = '#/'; }); await sleep(2000);
  const opened = await page.evaluate(() => { const b = document.querySelector('[class*="menu-button"], [class*="nav-menu-label"], [class*="nav-menu-popup-label"]'); if (b) { b.click(); return true; } return false; });
  if (opened) { await sleep(900); await snap('menu'); }
  // trailer: abre o Trailer de alguns filmes (há vídeos do YouTube que o dono não deixa incorporar); basta um tocar pelo youtube-nocookie.com
  if (process.env.TRAILER !== '0') {
    L.trailers = [];
    for (const id of TRAILER_IDS) {
      await page.evaluate(x => { location.hash = x; }, '#/detail/movie/' + id); await sleep(6000);
      const before = L.embedBlocked.length;
      const clicked = await page.evaluate(() => { const b = [...document.querySelectorAll('button, [role=button]')].find(x => /^\s*Trailer\s*$/.test(x.textContent)); if (b) { b.click(); return true; } return false; });
      if (!clicked) { L.trailers.push({ id, clicked: false }); continue; }
      await sleep(8000);
      const ifr = await page.evaluate(() => [...document.querySelectorAll('iframe')].map(f => f.src));
      const nocookie = ifr.some(s => /^https:\/\/www\.youtube-nocookie\.com\/embed\//.test(s));
      const youtubeDireto = ifr.some(s => /^https:\/\/www\.youtube\.com\/embed\//.test(s));
      const blocked = L.embedBlocked.length > before;
      const embedOk = L.ytEmbed.some(c => c === 200);
      L.trailers.push({ id, clicked: true, nocookie, youtubeDireto, embedOk, blocked, iframe: (ifr[0] || '').slice(0, 90) });
      if (youtubeDireto) L.problems.push('trailer ' + id + ': iframe do youtube.com em vez do youtube-nocookie.com');
      // "tocou" = o iframe do youtube-nocookie.com carregou (200) e a API do YouTube respondeu; "blocked" = o próprio YouTube recusou a incorporação daquele vídeo
      // (acontece também antes desta mudança, com o youtube.com, nas máquinas do CI): fica registado e o primeiro que não for recusado fecha o teste
      if (nocookie && embedOk) { L.trailerOk = id; if (!blocked) { L.trailerPlays = id; await snap('player-trailer'); break; } }
    }
    if (!L.trailerOk) L.problems.push('trailer: nenhum iframe youtube-nocookie.com carregou (' + JSON.stringify(L.trailers) + ')');
  }
  // anfitriões pedidos
  Object.keys(L.hosts).forEach(h => { if (HOST_BAD.test(h) && !((L.hostUrls[h] || []).length && (L.hostUrls[h] || []).every(u => /^https?:\/\/www\.strem\.io\/images\//.test(u)))) L.problems.push('pedido a ' + h + ' (x' + L.hosts[h] + ') ex.: ' + (L.hostUrls[h] || []).join(' ; ')); });
  if (L.console.length) L.console.forEach(c => L.problems.push('consola: ' + c));
  L.pageerrors.forEach(c => L.problems.push('pageerror: ' + c));
  L.sameOriginFail.forEach(c => L.problems.push('ficheiro do site em falta: ' + c));
  if (!P.app && L.routes['#/settings'] === undefined) L.problems.push('sem rota settings');
  await fs.promises.writeFile(`${dir}/report.json`, JSON.stringify(L, null, 1));
  await ctx.close();
  return L;
}

// Início com os ficheiros data/*.json a falhar: tem de aparecer sem erros (linha com "Tentar de novo")
async function semDados(browser, P, log) {
  const name = `${TAG}-semdados-${P.key}`; const dir = `${OUT}/${name}`; fs.mkdirSync(dir, { recursive: true });
  const ctx = await newCtx(browser, P);
  if (MOCK) await routeResto(ctx);
  await routeApi(ctx, { user: false, addons: [] });
  if (MOCK) await routeCinemeta(ctx);
  await ctx.route(/\/data\/[^/]*\.json/, r => r.fulfill({ status: 404, body: 'nao' }));
  const page = await ctx.newPage();
  const L = { name, pageerrors: [], problems: [], baby: 0 };
  page.on('pageerror', e => L.pageerrors.push(String(e).slice(0, 240)));
  page.on('request', r => { if (/baby-beamup|stremio-netflix-catalog/.test(r.url())) L.baby++; });
  await page.goto(BASE, { waitUntil: 'load' }); await sleep(4000);
  const home = await page.evaluate(() => ({ home: !!document.getElementById('gf-home'), chars: (document.getElementById('gf-home') || { innerText: '' }).innerText.length, svcs: document.querySelectorAll('.gf-nv-svc, .gf-card[data-service]').length }));
  // abre o primeiro serviço (Netflix) com os ficheiros a falhar: as fileiras mostram a mensagem em vez de rebentar
  const opened = await page.evaluate(() => { const c = document.querySelector('.gf-nv-svc, .gf-card[data-service]'); if (c) { c.click(); return true; } return false; });
  await sleep(4500);
  const info = await page.evaluate(() => ({ rows: document.querySelectorAll('.gf-row').length, msgs: [...document.querySelectorAll('.gf-row-msg')].map(x => x.textContent.trim().slice(0, 60)).slice(0, 4), body: document.body.innerText.length }));
  info.inicio = home;
  L.info = info; L.opened = opened;
  await page.screenshot({ path: `${dir}/semdados.png` }).catch(() => {});
  if (ENGINE !== 'chromium') { L.info.nota = 'WebKit: o bloqueio de data/*.json pode não ser aplicado pelo Playwright; só informação'; } else {
  if (!home.home || home.chars < 20 || !home.svcs) L.problems.push('Início não desenhou os serviços com data/*.json a falhar ' + JSON.stringify(home));
  if (!opened || !info.rows) L.problems.push('o serviço não abriu fileiras com data/*.json a falhar ' + JSON.stringify(info));
  if (!info.msgs.length) L.problems.push('as fileiras sem dados não mostram mensagem');
  }
  if (L.baby) L.problems.push('pedido ao catálogo baby-beamup (x' + L.baby + ')');
  L.pageerrors.forEach(e => L.problems.push('pageerror: ' + e));
  await fs.promises.writeFile(`${dir}/report.json`, JSON.stringify(L, null, 1));
  await ctx.close();
  return L;
}

(async () => {
  const launch = { args: ENGINE === 'chromium' ? ['--no-sandbox'] : [] }; if (CHROME) launch.executablePath = CHROME;
  const browser = await pw[ENGINE].launch(launch);
  const names = ONLY.length ? ONLY : Object.keys(PROFILES);
  const summary = []; let bad = 0;
  for (const n of names) {
    const P = Object.assign({ key: n }, PROFILES[n]);
    for (const mode of MODES) {
      try {
        const L = await volta(browser, `${TAG}-${n}-${mode}`, P, mode);
        console.log(`[${n}/${mode}] rotas=${Object.keys(L.routes).length} problemas=${L.problems.length}`); L.problems.forEach(p => console.log('   - ' + p));
        console.log('   info trailers: ' + JSON.stringify(L.trailers || []) + '\n   info 4xx de terceiros: ' + JSON.stringify(L.thirdFail) + '\n   info anfitriões: ' + Object.keys(L.hosts).join(', '));
        bad += L.problems.length; summary.push({ n, mode, problems: L.problems.length, hosts: Object.keys(L.hosts), hiddenBad: Object.values(L.routes).reduce((a, r) => a + ((r.hiddenBadLinks || []).length), 0) });
      } catch (e) { console.log(`[${n}/${mode}] FALHOU ${e.message}`); bad++; }
    }
    try {
      const L = await semDados(browser, P);
      console.log(`[${n}/sem-dados] problemas=${L.problems.length} ${JSON.stringify(L.info)}`); L.problems.forEach(p => console.log('   - ' + p)); bad += L.problems.length;
    } catch (e) { console.log(`[${n}/sem-dados] FALHOU ${e.message}`); bad++; }
  }
  fs.mkdirSync(OUT, { recursive: true });
  fs.writeFileSync(`${OUT}/resumo.json`, JSON.stringify({ bad, summary }, null, 1));
  console.log('TOTAL de problemas:', bad);
  await browser.close();
  process.exit(bad ? 1 : 0);
})();
