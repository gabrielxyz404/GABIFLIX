// Ponte da app de Windows: o mesmo contrato da ponte do Mac (mac/Sources/main.swift, BRIDGE_JS), por cima do chrome.webview do WebView2.
// Só a página da própria app (janela principal, mesma origem) a recebe; o C# volta a confirmar a origem em cada mensagem.
(function () {
  if (window.top !== window || location.origin !== '__ORIGIN__' || !window.chrome || !chrome.webview) return;
  function post(h, b) { chrome.webview.postMessage({ h: h, b: b }); }
  function handler(h) { return { postMessage: function (b) { post(h, b); } }; }
  // poupança de bateria, ligação medida ou pouca memória livre: a página não adianta pedidos (ver Conditions.cs)
  if (__SAVE__ && navigator.connection) try { Object.defineProperty(navigator.connection, 'saveData', { get: function () { return true; } }); } catch (e) {}
  window.webkit = { messageHandlers: { frameplay: handler('frameplay'), gfmac: handler('gfmac') } };
  function session(url, subs, type, id, start, extra) {
    post('frameplay', { url: String(url || ''), subs: String(subs || '[]'), type: String(type || ''), id: String(id || ''), start: String(start || '0'), extra: String(extra || '') });
  }
  window.FramePlayNative = window.GabiFlixNative = {
    playSession: function (url, subs, type, id, start) { session(url, subs, type, id, start, ''); },
    playSessionX: session,
    // o trailer toca na própria página (ui/js/trailer.js, o mesmo do telemóvel); sem ele, abre no navegador
    playTrailer: function (id, title) {
      if (!(window.FP && FP.trailer && FP.trailer.open(String(id || ''), String(title || '')))) window.open('https://www.youtube.com/watch?v=' + encodeURIComponent(id));
    },
    checkUpdate: function () { post('gfmac', { cmd: 'checkUpdate' }); },
    version: function () { return 5; }
  };
  // a janela do Windows tem a sua própria barra de título: o cabeçalho não precisa de guardar espaço para os botões do Mac
  function noTrafficLights() { if (document.documentElement) document.documentElement.setAttribute('data-fp-fs', ''); }
  noTrafficLights(); document.addEventListener('DOMContentLoaded', noTrafficLights);

  function back(blurFirst) {
    var a = document.activeElement;
    if (blurFirst && a && (a.tagName === 'INPUT' || a.tagName === 'TEXTAREA')) { a.blur(); return; }
    if (window.gfBack) window.gfBack();
  }
  function search(n) {
    var i = document.querySelector('[class*="search-input"] input, input.fp-search-input, input[type="text"]');
    if (i) i.focus(); else if (n < 15) setTimeout(function () { search(n + 1); }, 150);
  }
  function reload() { if (window.gfUpdateApp) window.gfUpdateApp(); else location.reload(); }
  var full = false;
  window.gfWinFullscreen = function (on) { full = !!on; };
  var routes = { '1': '#/', '2': '#/library', '4': '#/addons', ',': '#/settings', 'f': '#/search' };
  window.addEventListener('keydown', function (e) {
    if (!e.isTrusted) return;   // o gfBack fecha menus com um Esc sintético: esse segue para a página
    var k = e.key.length === 1 ? e.key.toLowerCase() : e.key, done = true;
    if (k === 'Escape') { if (full && !document.fullscreenElement) post('gfmac', { cmd: 'exitFullscreen' }); else back(true); }
    else if (k === 'F11') post('gfmac', { cmd: 'fullscreen' });
    else if (k === 'F5') reload();
    else if (e.altKey && !e.ctrlKey && k === 'ArrowLeft') back(false);
    else if (e.ctrlKey && !e.altKey && !e.shiftKey && routes[k]) { location.hash = routes[k]; if (k === 'f') setTimeout(function () { search(0); }, 250); }
    else if (e.ctrlKey && !e.altKey && k === '[') back(false);
    else if (e.ctrlKey && !e.altKey && k === ']') history.forward();
    else if (e.ctrlKey && !e.altKey && k === 'r') reload();
    else done = false;
    if (done) { e.preventDefault(); e.stopImmediatePropagation(); }
  }, true);
  // botão lateral do rato: voltar como a app (o histórico do navegador mostrava a página anterior por baixo)
  window.addEventListener('mouseup', function (e) { if (e.button === 3) { e.preventDefault(); back(false); } else if (e.button === 4) e.preventDefault(); }, true);
})();
