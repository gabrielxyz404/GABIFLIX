/* IFrame API de MENTIRA só para a prova do trailer do telemóvel (trailer_tel.py): liga-se à moldura que o trailer.js criou (YT.Player(iframe, {events})),
   sem rede. O id vem do src da moldura: "ERR<n>..." dá o erro n (ex.: ERR153abc12 -> 153), qualquer outro toca (estados 3 e depois 1). Regista o que acontece em window.__yt. */
(function () {
  window.__yt = { created: [], destroyed: 0, calls: [] };
  function Player(el, o) {
    var self = this, src = (el && el.src) || '', m = /\/embed\/([^?]+)/.exec(src), id = m ? m[1] : '';
    window.__yt.created.push({ tag: el && el.tagName, id: id, src: src });
    self.o = o; self.st = -1;
    var er = /^ERR(\d+)/.exec(id);
    setTimeout(function () {
      if (er) { o.events.onError({ data: +er[1], target: self }); return; }
      o.events.onReady({ target: self });
    }, 150);
  }
  Player.prototype.playVideo = function () { var s = this; window.__yt.calls.push('play'); o3(s, 3); setTimeout(function () { o3(s, 1); }, 200); };
  function o3(s, n) { s.st = n; s.o.events.onStateChange({ data: n, target: s }); }
  Player.prototype.destroy = function () { window.__yt.destroyed++; };
  window.YT = { Player: Player };
  setTimeout(function () { window.onYouTubeIframeAPIReady && window.onYouTubeIframeAPIReady(); }, 0);
})();
