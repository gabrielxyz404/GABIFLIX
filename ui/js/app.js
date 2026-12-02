// Arranque: estado em cache primeiro (a Início abre já), depois a rede em segundo plano.
(function (w) {
    'use strict';
    var FP = w.FP;
    FP.store.start();
    FP.on('signedout', function () { FP.router.go('#/login'); });
    // ?ui=off nesta página: volta à app anterior (fica guardado; ?ui=nova na raiz volta a ligar)
    if (/[?&]ui=off\b/.test(location.search)) { FP.ls.set('fp-ui', 'off'); location.replace('../' + location.hash); return; }
    // botão Voltar da app Android: fecha o menu aberto; senão responde 'none' e a app faz o Voltar normal da página
    w.gfBack = function () { return FP.closeMenu && FP.closeMenu() ? true : 'none'; };
    FP.router.start(document.getElementById('view'));
    var l = document.getElementById('boot'); if (l) l.remove();
    if (w.performance && performance.mark) performance.mark('fp-interactive');
})(window);
