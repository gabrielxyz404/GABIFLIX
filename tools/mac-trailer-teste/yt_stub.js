/* IFrame API de MENTIRA, só para os testes automáticos do Mac (--gf-test-trailer-api); cópia da da TV com um modo de erro: um videoId que começa por "ERR" + número
   dá esse erro (ex.: ERR153abcd -> 153, "não pode ser embebido") em vez de tocar. Implementa o que a TrailerOverlayView usa de YT.Player e
   desenha um ecrã que diz "PLAYER SIMULADO" para ninguém confundir com o YouTube. Estados: -1 UNSTARTED, 1 PLAYING, 2 PAUSED, 3 BUFFERING, 0 ENDED. */
(function () {
  function Player(el, o) {
    var self = this, host = typeof el === 'string' ? document.getElementById(el) : el;
    self.o = o; self.st = -1; self.t = 0; self.d = 212; self.timer = null;
    host.innerHTML = '<div id=sim style="position:fixed;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center;font:600 54px sans-serif;color:#fff;background:linear-gradient(120deg,#0b1a3a,#4a1d6b,#0b3a3a);background-size:300% 300%">PLAYER SIMULADO<div style="font:28px sans-serif;margin-top:18px;opacity:.8" id=simt>0.0 s</div><div style="font:22px sans-serif;margin-top:10px;opacity:.6">(teste automático: não é o YouTube)</div></div>';
    self.simt = document.getElementById('simt');
    var er = /^ERR(\d+)/.exec(o.videoId || '');
    if (er) { setTimeout(function () { o.events && o.events.onError && o.events.onError({ data: +er[1], target: self }); }, 250); return; }
    setTimeout(function () { o.events && o.events.onReady && o.events.onReady({ target: self }); }, 250);
  }
  Player.prototype._set = function (s) { this.st = s; var o = this.o; o.events && o.events.onStateChange && o.events.onStateChange({ data: s, target: this }); };
  Player.prototype._run = function () {
    var self = this; clearInterval(self.timer);
    self.timer = setInterval(function () {
      if (self.st !== 1) return;
      self.t += 0.1; self.simt.textContent = self.t.toFixed(1) + ' s';
      document.getElementById('sim').style.backgroundPosition = ((self.t * 20) % 100) + '% 50%';
      if (self.t >= self.d) { clearInterval(self.timer); self._set(0); }
    }, 100);
  };
  Player.prototype.playVideo = function () { var self = this; if (self.st === 1 || self.st === 3) return; self._set(3); setTimeout(function () { self._set(1); self._run(); }, 400); };
  Player.prototype.pauseVideo = function () { if (this.st === 1 || this.st === 3) this._set(2); };
  Player.prototype.seekTo = function (t) { this.t = Math.max(0, Math.min(this.d, t)); this.simt.textContent = this.t.toFixed(1) + ' s'; };
  Player.prototype.getCurrentTime = function () { return this.t; };
  Player.prototype.getDuration = function () { return this.d; };
  Player.prototype.getPlayerState = function () { return this.st; };
  Player.prototype.unloadModule = function () {}; Player.prototype.setPlaybackQuality = function () {};
  window.YT = { Player: Player };
  setTimeout(function () { window.onYouTubeIframeAPIReady && window.onYouTubeIframeAPIReady(); }, 0);
})();
