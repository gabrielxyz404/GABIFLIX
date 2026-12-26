// Pesquisar: catálogos de pesquisa dos addons da conta + o índice em português do FramePlay, histórico (localStorage search_history) e filtro Filmes/Séries.
(function (w) {
    'use strict';
    var FP = w.FP, el = FP.el;
    var WAIT = 6000, HIST = 'search_history', FILTER = 'gf-search-filter', SKIP = { channel: true, tv: true };   // canais e TV ao vivo não entram na grade

    // ---------- consulta (#/search?search=...) ----------
    function queryFromHash() {
        var m = location.hash.match(/^#\/search(?:\?(.*))?$/);
        if (!m) return null;
        return new URLSearchParams(m[1] || '').get('search') || '';
    }
    FP.searchGo = function (q) { location.hash = '#/search?' + new URLSearchParams({ search: q }).toString(); };

    // ---------- histórico ----------
    function uid() {
        var p = FP.ls.getJSON('profile', null), u = p && p.auth && p.auth.user && p.auth.user._id;
        return u || FP.ls.get('fp.uid') || '';
    }
    function readHist() {
        var h = FP.ls.getJSON(HIST, null), u = uid();
        if (!h || typeof h !== 'object' || !h.items || (h.uid && u && h.uid !== u)) return { uid: u, items: {} };
        return h;
    }
    function history() {
        var h = readHist();
        return Object.keys(h.items).map(function (q) { return { q: q, t: Date.parse(h.items[q]) || 0 }; }).filter(function (x) { return x.q; })
            .sort(function (a, b) { return b.t - a.t; }).slice(0, 10).map(function (x) { return x.q; });
    }
    function addHist(q) {
        var h = readHist(); if (!h.uid) h.uid = uid();
        h.items[q] = new Date().toISOString();
        var ks = Object.keys(h.items);
        if (ks.length > 200) ks.sort(function (a, b) { return Date.parse(h.items[a]) - Date.parse(h.items[b]); }).slice(0, ks.length - 200).forEach(function (k) { delete h.items[k]; });
        FP.ls.setJSON(HIST, h);
    }
    function clearHist() { var h = readHist(); h.items = {}; FP.ls.setJSON(HIST, h); }
    // o histórico é da conta: guarda o código do utilizador se ainda não estiver guardado
    if (FP.api && FP.api.signedIn() && !uid()) FP.api.getUser().then(function (u) { if (u && u._id) FP.ls.set('fp.uid', u._id); }).catch(function () {});

    // ---------- índice de títulos em português: um só, em data.js (FP.data.index), partilhado com o Mais Tarde ----------
    var norm = FP.data.norm;
    // aquece o índice antes de a pessoa abrir a Pesquisa (ao tocar no separador ou no campo): a primeira pesquisa já o encontra pronto
    FP.searchWarm = function () { FP.data.nomes(function () {}); };
    // o que se escreveu -> os termos a procurar, os mesmos em qualquer língua (regra em pesquisa-regra.js, igual à da TV)
    function termosDe(q, G) { return FP.pesquisaRegra.termos(norm(q), FP.data.indexNow() || [], G); }
    var LIMITE = 60;
    function localList(T) { var idx = FP.data.indexNow(); return idx && T ? FP.pesquisaRegra.procurar(idx, T, LIMITE) : []; }

    // ---------- catálogos de pesquisa dos addons da conta ----------
    function searchCatalogs(addons) {
        var out = [];
        (addons || []).forEach(function (a) {
            var m = a && a.manifest; if (!m || !Array.isArray(m.catalogs)) return;
            var base = FP.addons.base(a);
            if (!/^https?:/.test(base) || !hasCatalogResource(m)) return;
            m.catalogs.forEach(function (c) {
                if (!c || !c.id || !c.type || SKIP[c.type]) return;
                var ex = c.extra || [], ok = false, other = false, skip = false;
                ex.forEach(function (e) { if (e && e.name === 'search') ok = true; else if (e && e.name === 'skip') skip = true; else if (e && e.isRequired) other = true; });
                (c.extraSupported || []).forEach(function (n) { if (n === 'search') ok = true; else if (n === 'skip') skip = true; });
                (c.extraRequired || []).forEach(function (n) { if (n !== 'search') other = true; });
                if (ok && !other) out.push({ base: base, type: c.type, id: c.id, skip: skip });
            });
        });
        return out;
    }
    function hasCatalogResource(m) { return (m.resources || []).some(function (r) { return r === 'catalog' || (r && r.name === 'catalog'); }); }
    function catUrl(c, q, skip) { return c.base + '/catalog/' + encodeURIComponent(c.type) + '/' + encodeURIComponent(c.id) + '/search=' + encodeURIComponent(q) + (skip ? '&skip=' + skip : '') + '.json'; }

    // ---------- pesquisa pelo nome na língua da app (addon público TMDB, sem chave) ----------
    // O Cinemeta só conhece nomes em inglês («a besta» não dá «Beast»): o addon TMDB pesquisa nos nomes da língua pedida e devolve o título localizado com o código IMDb.
    // Códigos «tmdb:123» convertem-se em «tt…» pela ficha (os que não convertem ficam de fora). Qualquer falha dá lista vazia: a pesquisa segue só com o resto.
    var TM_BASE = 'https://tmdb.elfhosted.com/', TM_LANGS = { pt: ['pt-PT', 'pt-BR', 'en-US'], en: ['en-US', 'pt-PT'], es: ['es-ES', 'en-US'], fr: ['fr-FR', 'en-US'], de: ['de-DE', 'en-US'] }, tmCatMem = {}, tmImdb = {}, TM_MAX = 6, TM_ALL = 20;   // TM_MAX: os que precisam da ficha para saber o código; TM_ALL: os que já o trazem
    // sempre em português E em inglês, seja qual for a língua da app: «a besta» e «beast» dão o mesmo filme (o TMDB também casa os títulos alternativos)
    function tmRoot(tag) { return TM_BASE + encodeURIComponent('{"language":"' + tag + '"}'); }
    function getJ(url, ctl, ms) {
        return FP.fetch(url, { signal: ctl ? ctl.signal : undefined, timeout: ms || 8000 }).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); });
    }
    // catálogos de pesquisa do addon (pelo manifesto; sem ele, o «tmdb.search» de sempre)
    function tmCats(tag, ctl) {
        if (tmCatMem[tag]) return tmCatMem[tag];
        var fb = [{ type: 'movie', id: 'tmdb.search' }, { type: 'series', id: 'tmdb.search' }];
        tmCatMem[tag] = getJ(tmRoot(tag) + '/manifest.json', ctl, 6000).then(function (mf) {
            var out = [];
            ((mf && mf.catalogs) || []).forEach(function (c) {
                if (!c || !c.id || (c.type !== 'movie' && c.type !== 'series')) return;
                var ok = (c.extra || []).some(function (e) { return e && e.name === 'search'; }) || (c.extraSupported || []).indexOf('search') >= 0;
                var need = (c.extra || []).some(function (e) { return e && e.isRequired && e.name !== 'search'; });
                if (ok && !need) out.push({ type: c.type, id: c.id });
            });
            return out.length ? out : fb;
        }, function () { delete tmCatMem[tag]; return fb; });
        return tmCatMem[tag];
    }
    // «tmdb:123» -> «tt…» pela ficha do próprio addon; null se não der
    function tmToImdb(tag, type, id, ctl) {
        var ck = type + '/' + id;
        if (tmImdb[ck]) return tmImdb[ck];   // o código IMDb não depende da língua: pedido uma só vez
        tmImdb[ck] = getJ(tmRoot(tag) + '/meta/' + type + '/' + encodeURIComponent(id) + '.json', ctl, 6000).then(function (d) {
            var m = (d && d.meta) || {}, c = [m.imdb_id, m.id];
            for (var i = 0; i < c.length; i++) if (/^tt\d+$/.test(String(c[i] || ''))) return c[i];
            return null;
        }, function () { return null; }).then(function (tt) { if (!tt) delete tmImdb[ck]; return tt; });
        return tmImdb[ck];
    }
    function tmOne(tag, c, term, ctl, raw) {
        return getJ(tmRoot(tag) + '/catalog/' + c.type + '/' + encodeURIComponent(c.id) + '/search=' + encodeURIComponent(term) + '.json', ctl).then(function (d) {
            var metas = ((d && d.metas) || []).filter(function (m) { return m && m.id && m.name; });
            metas.forEach(function (m) { raw.push(Object.assign({}, m, { type: c.type })); });   // a resposta toda, para a secção da pessoa
            var fichas = 0;
            metas = metas.slice(0, TM_ALL).filter(function (m) { return /^tt\d+$/.test(String(m.id)) || /^tt\d+$/.test(String(m.imdb_id)) || fichas++ < TM_MAX; });
            return Promise.all(metas.map(function (m) {
                var o = Object.assign({}, m, { type: c.type });
                if (/^tt\d+$/.test(String(m.id))) return o;
                if (/^tt\d+$/.test(String(m.imdb_id))) { o.id = m.imdb_id; return o; }   // o resultado já traz o código IMDb: sem pedir a ficha
                if (!/^tmdb:\d+$/.test(String(m.id))) return null;
                return tmToImdb(tag, c.type, m.id, ctl).then(function (tt) { if (!tt) return null; o.id = tt; return o; });
            })).then(function (l) { return l.filter(Boolean).filter(function (m) { return !isJunk(m, false); }); });
        }).catch(function () { return []; });
    }
    // todas as línguas e os dois tipos em paralelo; ordem: 1.ª língua (filmes e séries intercalados), depois as outras
    // o 1.º termo em todas as línguas; os outros (o nome português, o que se escreveu) só na 1.ª, que chega: o TMDB procura em todos os nomes que conhece
    function tmSearch(terms, ctl) {
        var tags = TM_LANGS[FP.lang()] || TM_LANGS.pt, jobs = [];
        terms.filter(function (t) { return norm(t).length >= 2; }).forEach(function (term, i) { (i ? tags.slice(0, 1) : tags).forEach(function (tag) { jobs.push([tag, term]); }); });
        if (!jobs.length) return Promise.resolve({ items: [], lists: [] });
        var raws = jobs.map(function () { return []; });
        return Promise.all(jobs.map(function (j, t) {
            return tmCats(j[0], ctl).then(function (cats) { return Promise.all(cats.map(function (c) { return tmOne(j[0], c, j[1], ctl, raws[t]); })); });
        })).then(function (byLang) {
            var out = [], seen = {}, all = [];
            byLang.forEach(function (lists) { all = all.concat(lists);
                var max = Math.max.apply(null, [0].concat(lists.map(function (l) { return l.length; })));
                for (var i = 0; i < max; i++) lists.forEach(function (l) { var m = l[i]; if (m && !seen[m.id]) { seen[m.id] = 1; out.push(m); } });
            });
            return { items: out, lists: all, raws: [].concat.apply([], raws) };
        }, function () { return { items: [], lists: [] }; });
    }
    // ---------- pesquisa por ator ou realizador ----------
    // A pesquisa do addon TMDB já mistura a filmografia da pessoa com os títulos, e cada resultado traz o elenco e a realização: separam-se aqui, sem pedidos a mais.
    // O termo tem de ser palavras inteiras do nome (a última pode ir a meio, com 4+ letras) e a pessoa tem de aparecer em 3 títulos (ou o termo ser o nome completo).
    // É a mesma regra de tv/LocalSearch.person.
    function nameHas(name, tokens) {
        var w = norm(name).trim().split(' ');
        return tokens.every(function (t, i) { return w.indexOf(t) >= 0 || (i === tokens.length - 1 && t.length >= 4 && w.some(function (x) { return x.indexOf(t) === 0; })); });
    }
    function personIn(metas, q) {
        var nq = norm(q).trim(), tokens = nq.split(' '), who = {};
        if (nq.length < 3) return null;
        metas.forEach(function (m) {
            var id = /^tt\d+$/.test(String(m.imdb_id)) ? m.imdb_id : /^tt\d+$/.test(String(m.id)) ? m.id : '';
            if (!id || isJunk(m, false)) return;
            var ex = m.app_extras || {};
            function add(p, dir) {
                var name = String((p && p.name) || p || '').trim();
                if (!name || !nameHas(name, tokens)) return;
                var k = norm(name).trim(), e = who[k] || (who[k] = { name: name, photo: '', n: 0, dirs: 0, ids: {}, items: [] });
                if (!e.photo && p && /^https:\/\//.test(p.photo || '')) e.photo = p.photo;
                if (e.ids[id]) return;
                e.ids[id] = 1; e.n++; if (dir) e.dirs++;
                e.items.push({ id: id, type: m.type, name: m.name, poster: m.poster || '', releaseInfo: m.releaseInfo || m.year || '', self: /^(self|himself|herself)\b|\(self\)/i.test((p && p.character) || '') });
            }
            (ex.cast || []).forEach(function (p) { add(p, false); });
            (ex.directors || []).concat(m.director || []).forEach(function (p) { add(p, true); });
        });
        var best = null;
        Object.keys(who).forEach(function (k) {
            var e = who[k];
            if (e.n >= 3 || (k === nq && tokens.length > 1)) if (!best || e.n > best.n) best = e;
        });
        if (!best) return null;
        // pessoa clara (3+ títulos e o dobro de qualquer outra): o addon também traz filmografia sem ela no elenco do resultado (ex.: participações em séries);
        // é tudo o que não tem nenhuma das palavras no título, em nenhuma língua. Os catálogos do Cinemeta respondem igual: ver collect()
        var clear = best.n >= 3 && Object.keys(who).every(function (k) { return who[k] === best || who[k].n * 2 <= best.n; });
        if (clear) {
            var named = {};
            metas.forEach(function (m) { if (titleHas(m.name, tokens)) named[m.imdb_id || m.id] = 1; });
            metas.forEach(function (m) {
                var id = /^tt\d+$/.test(String(m.imdb_id)) ? m.imdb_id : /^tt\d+$/.test(String(m.id)) ? m.id : '';
                if (!id || best.ids[id] || named[m.imdb_id || m.id] || isJunk(m, false)) return;
                best.ids[id] = 1;
                best.items.push({ id: id, type: m.type, name: m.name, poster: m.poster || '', releaseInfo: m.releaseInfo || m.year || '', self: false });
            });
        }
        return { name: best.name, photo: best.photo, director: best.dirs * 2 > best.n, items: best.items, clear: clear, full: tokens.length > 1 && norm(best.name).trim() === nq };
    }
    // o título tem alguma das palavras do termo (ou começa por ela, com 4+ letras: «Pascale»)
    function titleHas(name, tokens) {
        var w = norm(name || '').trim().split(' ');
        return tokens.some(function (t) { return w.indexOf(t) >= 0 || (t.length >= 4 && w.some(function (x) { return x.indexOf(t) === 0; })); });
    }
    // «a besta 2022» / «2022 a besta»: o ano desambigua (os catálogos por nome não o entendem); devolve { name, year }
    function splitYear(q) {
        var t = String(q || '').trim(), m = t.match(/^(.+?)\s+((?:19|20)\d\d)$/) || t.match(/^((?:19|20)\d\d)\s+(.+)$/), a, b;
        if (!m) return { name: t, year: '' };
        a = m[1]; b = m[2];
        return /^(?:19|20)\d\d$/.test(a) ? { name: b, year: a } : { name: a, year: b };
    }

    // ---------- limpeza e ordem ----------
    var JUNK = /\b(reactions?|reacts?|blind wave|abridged|fan film|fan edit|trailers?|teasers?|making of|behind the scenes)\b/;
    var failedPoster = {};   // ids cuja capa não carregou de nenhuma maneira: vão para o fim
    function yearOf(m) { return String(m.releaseInfo || m.year || '').trim(); }
    function isJunk(m, local) {
        if (JUNK.test(norm(m.name || ''))) return true;
        return !local && !yearOf(m) && !m.poster;
    }
    // capas por ordem: a do catálogo, a média do metahub, a do índice local (mesmo código)
    function posterChain(m) {
        var out = [];
        function add(u) { if (u && out.indexOf(u) < 0) out.push(u); }
        add(m.poster);
        if (/^tt\d+$/.test(m.id || '')) add('https://images.metahub.space/poster/medium/' + m.id + '/img');
        var map = FP.data.indexMap && FP.data.indexMap(), e = map && map[m.id]; if (e) add(e.poster);
        return out;
    }
    // ordem: título igual ao termo (e do ano pedido, se houver) primeiro, depois o do ano pedido, depois o título igual, o resto; capa que falhou por último; a ordem de chegada mantém-se dentro de cada grupo
    function rank(items, keys, year, alt, rr) {
        function g(m) {
            if (failedPoster[m.id]) return 4;
            var ex = ((alt && alt[m.id]) || [nkey(m.name || '')]).some(function (n) { return keys[n] === 1; }), ym = !!year && yearOf(m).slice(0, 4) === year;
            return ex && (ym || !year) ? 0 : ym ? 1 : ex ? 2 : 3;
        }
        // dentro de cada grupo: o mais popular primeiro (soma de 1/(posição) nas listas de cada fonte: o que várias fontes põem no topo ganha), depois a ordem de chegada
        return items.map(function (m, i) { return { m: m, i: i, g: g(m), r: (rr && rr[m.id]) || 0 }; }).sort(function (a, b) { return a.g - b.g || b.r - a.r || a.i - b.i; }).map(function (x) { return x.m; });
    }
    // chave de comparação de títulos: sem acentos, maiúsculas, pontuação nem artigo inicial («A Besta» = «besta», «The Godfather» = «godfather»)
    var ART = { a: 1, o: 1, as: 1, os: 1, um: 1, uma: 1, the: 1, an: 1, el: 1, la: 1, le: 1, les: 1, los: 1, las: 1, l: 1, der: 1, die: 1, das: 1 };
    function nkey(s) {
        var n = norm(s).trim(), t = n.split(' ');
        return t.length > 1 && ART[t[0]] ? t.slice(1).join(' ') : n;
    }

    // junta tudo: primeiro o índice em português; depois os catálogos intercalados (1º filme, 1ª série, 2º filme...), sem repetir códigos
    // T: os termos do que se escreveu (termosDe); Ty: os do nome sem o ano («a besta 2022»)
    function collect(q, cats, got, tm, T, Ty) {
        var sp = splitYear(q), keys = {}, palavras = [], localIds = {}, imap = FP.data.indexMap && FP.data.indexMap();
        var lists = [], loading = !!(tm && !tm.done);
        cats.forEach(function (c, i) {
            var r = got[i];
            if (r === undefined) { loading = true; return; }
            if (r) lists.push(r.map(function (m) { var o = Object.assign({ type: c.type }, m), e = imap && imap[m.id]; if (e && e.type && e.type !== o.type) o.type = e.type; return o; }));   // o índice local já sabe o tipo certo
        });
        [T, Ty].forEach(function (x) { if (x) x.local.forEach(function (t) { var k = nkey(t); if (k) keys[k] = 1; palavras.push(t.split(' ')); }); });
        keys[nkey(sp.name)] = 1;
        var seen = {}, out = [], alt = {};   // alt: todos os nomes com que cada código apareceu («Beast» no Cinemeta, «A Besta» no TMDB): o termo igual a qualquer um conta
        var rr = {};
        function note(m) { if (m && m.id) (alt[m.id] = alt[m.id] || []).push(nkey(m.name || '')); }
        function pop(l) { l.forEach(function (m, i) { if (m && m.id) rr[m.id] = (rr[m.id] || 0) + 1 / (1 + i); }); }
        var meus = localList(T), semAno = sp.year ? localList(Ty) : [];
        pop(sp.year ? semAno : meus); (tm && tm.lists || []).forEach(pop); lists.forEach(pop);
        meus.concat(semAno).forEach(function (m) { note(m); (m.ns || []).concat((m.x || '').split('|')).forEach(function (n) { if (n) alt[m.id].push(nkey(n)); }); if (!seen[m.id]) { seen[m.id] = true; localIds[m.id] = 1; out.push(m); } });
        // depois o addon TMDB (nome na língua da app), antes dos catálogos da conta: é ele que dá «A Besta» a quem escreve em português
        (tm && tm.lists || []).forEach(function (l) { l.forEach(note); });   // todos os nomes (pt, br, en) do mesmo código contam como nome igual
        if (tm && tm.items) tm.items.forEach(function (m) { if (m.id && !seen[m.id] && !isJunk(m, false)) { seen[m.id] = true; out.push(m); } });
        var max = Math.max.apply(null, [0].concat(lists.map(function (l) { return l.length; })));
        for (var i = 0; i < max; i++) lists.forEach(function (l) { var m = l[i]; note(m); if (m && m.id && !seen[m.id] && !isJunk(m, false)) { seen[m.id] = true; out.push(m); } });
        // mesmo nome e ano: se só um tem capa fica esse (o 1.º se nenhum); com capa nos dois ficam os dois
        var byKey = {}, drop = {};
        out.forEach(function (m) {
            var key = norm(m.name || '') + '|' + yearOf(m); if (!yearOf(m)) return;
            var o = byKey[key];
            if (!o) { byKey[key] = m; return; }
            if (!o.poster && m.poster) { drop[o.id] = 1; byKey[key] = m; } else if (!(o.poster && m.poster)) drop[m.id] = 1;   // os dois com capa: são títulos diferentes (há dois «Beast» de 2022), ficam os dois
        });
        out = out.filter(function (m) { return !drop[m.id]; });
        // dois títulos com o mesmo nome (A Besta 2022 e 2024): o ano vai junto ao nome para se distinguirem
        var cnt = {};
        out.forEach(function (m) { var k = norm(m.name || ''); cnt[k] = (cnt[k] || 0) + 1; });
        out = out.map(function (m) { var y = yearOf(m).slice(0, 4); return cnt[norm(m.name || '')] > 1 && /^\d{4}$/.test(y) ? Object.assign({}, m, { dup: y }) : m; });
        var items = rank(out, keys, sp.year, alt, rr), person = null;
        // a secção da pessoa: os mais populares primeiro (quem várias fontes põem no topo), os documentários «no próprio papel» no fim; o que lá está sai dos resultados
        // por título, menos o que tem exatamente o nome procurado. Termo que é um título: os títulos ficam em cima
        var p = tm && tm.person;
        if (p) {
            var byId = {}, exact = function (m) { return (alt[m.id] || [nkey(m.name || '')]).some(function (n) { return keys[n] === 1; }); };
            out.forEach(function (m) { byId[m.id] = m; });
            var list = p.items.map(function (m, i) { return { m: byId[m.id] || m, i: i, self: m.self ? 1 : 0, r: rr[m.id] || 0 }; })
                .sort(function (a, b) { return a.self - b.self || b.r - a.r || a.i - b.i; }).map(function (x) { return x.m; });
            var inSec = {}; list.forEach(function (m) { inSec[m.id] = 1; });
            var tokens = norm(sp.name).trim().split(' '), byTitle = function (m) { return (alt[m.id] || [nkey(m.name || '')]).some(function (n) { return titleHas(n, tokens) || palavras.some(function (p) { return p.every(function (t) { return (' ' + n + ' ').indexOf(' ' + t) >= 0; }); }); }); };
            // o que o Cinemeta devolve para o nome e não tem o termo no título é dessa pessoa: vai para o fim da secção, não para o meio dos títulos
            if (p.clear) cats.forEach(function (c, i) {
                if (!/cinemeta/i.test(c.base) || !got[i]) return;
                got[i].forEach(function (x) { var m = byId[x.id]; if (m && !inSec[m.id] && !localIds[m.id] && !byTitle(m)) { inSec[m.id] = 1; list.push(m); } });
            });
            var titleFirst = items.some(exact) || (!p.full && items.some(byTitle));
            items = items.filter(function (m) { return !inSec[m.id] || exact(m); });
            items = items.filter(byTitle).concat(items.filter(function (m) { return !byTitle(m); }));
            var shownId = {}; items.forEach(function (m) { shownId[m.id] = 1; });
            person = { name: p.name, photo: p.photo, director: p.director, items: list.filter(function (m) { return !shownId[m.id]; }), titleFirst: titleFirst };
        }
        return { items: items, person: person, loading: loading, total: cats.length };
    }

    function detailHref(m) { return '#/detail/' + encodeURIComponent(m.type) + '/' + encodeURIComponent(m.id); }
    var onFail = null;
    function label(m) { var n = FP.nm(m); return m.dup && n ? n + ' (' + m.dup + ')' : n; }
    function key(m) { return m.id + (m.dup ? '|' + m.dup : ''); }
    function card(m, vis) {
        var a = el('a', 'fp-s-item'); a.href = detailHref(m); a.setAttribute('aria-label', label(m) || FP.t('Título')); a.setAttribute('data-fp', 'search-item');
        var box = el('span', 'fp-s-poster'), img = el('img');
        img.alt = ''; img.loading = 'lazy'; img.decoding = 'async';
        img.onload = function () { box.classList.add('img-ready'); if (vis) vis.unwatch(box); };
        var tried = [], first = posterChain(m)[0];
        function giveUp() { img.remove(); box.classList.add('no-img'); if (vis) vis.unwatch(box); if (!failedPoster[m.id]) { failedPoster[m.id] = 1; if (onFail) onFail(); } }
        img.onerror = function () {
            // tenta a capa seguinte (cada endereço só uma vez, sem ciclo); sem mais nenhuma, fica o nome e o cartão vai para o fim
            var next = posterChain(m).filter(function (u) { return tried.indexOf(u) < 0; })[0];
            if (next) { tried.push(next); img.src = FP.leve(next); } else giveUp();
        };
        if (first) { tried.push(first); img.src = FP.leve(first); if (vis) vis.watch(box); } else { box.classList.add('no-img'); failedPoster[m.id] = 1; }
        box.appendChild(img); box.appendChild(el('span', 'fp-s-fallback', label(m)));
        a.appendChild(box); a.appendChild(el('span', 'fp-s-name', label(m)));
        return a;
    }

    FP.router.add('search', function () {
        var page = el('main', 'fp-search'), root = el('div', 'fp-s'); page.appendChild(root);
        var vis = FP.visWatcher(), q = queryFromHash() || '', alive = true, cancel = function () {}, filter = null, data = null, lastSig = '', grid = null, grid2 = null, head = null, other = null, nodes = {};
        try { filter = sessionStorage.getItem(FILTER) || null; } catch (e) {}

        function chips() {
            var bar = root.querySelector('.fp-s-filters');
            if (bar) return bar;
            bar = el('div', 'fp-s-filters'); bar.setAttribute('role', 'group'); bar.setAttribute('aria-label', FP.t('Filtrar resultados'));
            [['movie', FP.t('Filmes')], ['series', FP.t('Séries')]].forEach(function (f) {
                var b = el('button', 'fp-s-chip', f[1]); b.type = 'button'; b.setAttribute('data-filter', f[0]); b.setAttribute('data-fp', 'search-filter-' + f[0]);
                b.addEventListener('click', function () {
                    filter = filter === f[0] ? null : f[0];
                    try { if (filter) sessionStorage.setItem(FILTER, filter); else sessionStorage.removeItem(FILTER); } catch (e) {}
                    lastSig = ''; window.scrollTo(0, 0); if (data) render();
                });
                bar.appendChild(b);
            });
            root.insertBefore(bar, root.firstChild);
            return bar;
        }
        function render() {
            var bar = chips();
            [].forEach.call(bar.children, function (b) { var on = b.getAttribute('data-filter') === filter; b.classList.toggle('is-active', on); b.setAttribute('aria-pressed', on ? 'true' : 'false'); });
            function pick(l) { return filter ? l.filter(function (m) { return m.type === filter; }) : l; }
            var items = pick(data.items), who = data.person, with_ = who ? pick(who.items) : [];
            var sig = (filter || '*') + '|' + items.map(key).join(',') + '|' + with_.map(key).join(',') + (who ? '|' + who.titleFirst : '') + '|' + (data.loading && !items.length ? 'L' : '');
            var body = root.querySelector('.fp-s-body');
            if (sig === lastSig && body) return;
            lastSig = sig;
            if (!body) { body = el('div', 'fp-s-body'); root.appendChild(body); }
            if (!items.length && !with_.length) {
                vis.stop(); vis = FP.visWatcher(); grid = null; grid2 = null; nodes = {};
                body.replaceChildren();
                if (data.loading || !data.total) {
                    var sk = el('div', 'fp-s-grid'); sk.setAttribute('data-fp', 'search-loading');
                    for (var i = 0; i < 9; i++) sk.appendChild(el('div', 'fp-s-skel'));
                    body.appendChild(sk);
                } else { var none = el('div', 'fp-s-empty', filter === 'movie' ? FP.t('Nenhum filme encontrado.') : filter === 'series' ? FP.t('Nenhuma série encontrada.') : FP.t('Nenhum resultado encontrado.')); none.appendChild(el('small', null, FP.t('Vê se está bem escrito ou tenta o título original.'))); body.appendChild(none); }
                return;
            }
            // se a grelha mudar (filtro, capa que falhou, fonte lenta), os cartões que já lá estão ficam (imagens e posição), só entram, saem ou mudam de sítio os que mudaram.
            // A secção da pessoa vem antes ou depois dos títulos pela ordem do CSS (as grelhas não mudam de sítio no DOM: o foco fica)
            if (!grid || grid.parentNode !== body) {
                vis.stop(); vis = FP.visWatcher(); nodes = {};
                grid = el('div', 'fp-s-grid'); grid2 = el('div', 'fp-s-grid fp-s-grid-who'); head = el('div', 'fp-s-person'); other = el('h2', 'fp-s-idle-title fp-s-other', FP.t('Outros resultados'));
                head.setAttribute('data-fp', 'search-person'); body.replaceChildren(grid, head, grid2, other);
            }
            var want = {};
            items.concat(with_).forEach(function (m) { want[key(m)] = 1; });
            Object.keys(nodes).forEach(function (id) { if (!want[id]) { vis.unwatch(nodes[id].firstChild); nodes[id].remove(); delete nodes[id]; } });
            function fill(g, list) {
                var ref = g.firstChild;
                list.forEach(function (m) {
                    var n = nodes[key(m)] || (nodes[key(m)] = card(m, vis));
                    if (n === ref) ref = ref.nextSibling; else g.insertBefore(n, ref);
                });
            }
            fill(grid, items); fill(grid2, with_);
            var first = !!with_.length && (!who.titleFirst || !items.length);
            grid.hidden = !items.length; head.hidden = grid2.hidden = !with_.length; other.hidden = !(first && items.length);
            head.style.order = grid2.style.order = first ? -1 : 1;
            if (with_.length) personHead(head, who);
        }
        function personHead(h, who) {
            if (h.__who === who.name + who.photo) return;
            h.__who = who.name + who.photo;
            var av = el('span', 'fp-s-person-av', who.name.charAt(0)), url = who.photo || (FP.people && FP.people.cached(who.name));
            if (url) { var im = el('img'); im.alt = ''; im.referrerPolicy = 'no-referrer'; im.onerror = function () { im.remove(); }; im.src = url; av.appendChild(im); }
            h.replaceChildren(av, el('h2', 'fp-s-idle-title', FP.t(who.director ? 'Realizado por {n}' : 'Com {n}', { n: who.name })));
        }

        // T6: 6 géneros à mão (tocar pesquisa pelo nome do género)
        function genresBox() {
            var g = el('section', 'fp-s-genres'); g.appendChild(el('h2', 'fp-s-idle-title', FP.t('Géneros')));
            var l = el('div', 'fp-s-genre-list');
            ['Ação', 'Comédia', 'Drama', 'Terror', 'Ficção científica', 'Animação'].forEach(function (n) {
                var a = el('a', 'fp-s-genre', FP.t(n)); a.href = '#/search?' + new URLSearchParams({ search: n }).toString(); a.setAttribute('data-fp', 'search-genre'); l.appendChild(a);
            });
            g.appendChild(l); return g;
        }
        function idle() {
            var items = history(), box = el('div', 'fp-s-idle');
            if (!items.length) { box.appendChild(el('div', 'fp-s-hint', FP.t('Pesquisar filmes e séries'))); box.appendChild(genresBox()); root.appendChild(box); return; }
            var head = el('div', 'fp-s-idle-head');
            head.appendChild(el('h2', 'fp-s-idle-title', FP.t('Pesquisas recentes')));
            var clear = el('button', 'fp-s-clear', FP.t('Limpar')); clear.type = 'button'; clear.setAttribute('data-fp', 'search-clear');
            clear.addEventListener('click', function () { clearHist(); root.replaceChildren(); idle(); });
            head.appendChild(clear); box.appendChild(head);
            var list = el('div', 'fp-s-recent');
            items.forEach(function (h) {
                var a = el('a', 'fp-s-chip fp-s-recent-item', h); a.href = '#/search?' + new URLSearchParams({ search: h }).toString(); a.setAttribute('data-fp', 'search-recent');
                list.appendChild(a);
            });
            box.appendChild(list); box.appendChild(genresBox()); root.appendChild(box);
        }

        function run() {
            var term = q.trim();
            addHist(q);
            data = { items: [], loading: true, total: 1 }; render();
            var got = [], cats = [], stopped = false, ctls = [], tm = { done: false, items: [], lists: [] };
            cancel = function () { stopped = true; clearTimeout(cap); clearTimeout(espera); ctls.forEach(function (c) { try { c.abort(); } catch (e) {} }); };
            // mostra tudo de uma vez, quando a última fonte responde (até lá, os cartões vazios): os resultados não vão entrando nem mudando de sítio. Uma fonte muito lenta não
            // prende a pesquisa: ao fim de WAIT aparece o que já houver, e o resto entra de uma só vez no fim
            var left = 3, capped = false;   // índice local, addon TMDB e catálogos da conta (cada catálogo soma um)
            function update() { if (stopped || !alive || (left > 0 && !capped)) return; data = collect(term, cats, got, tm, T, Ty); data.loading = left > 0; render(); }
            function doneOne() { left--; if (left <= 0) { clearTimeout(cap); update(); } }
            var cap = setTimeout(function () { capped = true; update(); }, WAIT);
            var rq = 0; onFail = function () { if (rq) return; rq = setTimeout(function () { rq = 0; update(); }, 500); };
            // primeiro os termos (índice e nomes em todas as línguas, já em memória quase sempre), depois tudo o resto ao mesmo tempo. Se demorarem, segue-se com o que se escreveu
            var T = null, Ty = null, foi = false, sp = splitYear(term);
            function comecar(G) {
                if (foi || stopped) return;
                foi = true; clearTimeout(espera);
                T = termosDe(term, G); Ty = sp.year ? termosDe(sp.name, G) : null;
                doneOne(); fora();
            }
            var espera = setTimeout(function () { comecar(undefined); }, 2500);
            FP.data.nomes(comecar);
            function fora() {
                // reconhecido: os nomes ingleses e portugueses; senão, o que a pessoa escreveu, tal e qual
                var X = Ty || T, termosFora = X.como ? X.fora : [sp.name], t0 = T.como ? T.fora : [term];
                var tctl = typeof AbortController === 'function' ? new AbortController() : null; if (tctl) ctls.push(tctl);
                tmSearch(termosFora, tctl).then(function (r) { tm.items = r.items; tm.lists = r.lists; tm.person = X.como === 'saga' ? null : personIn(r.raws || [], sp.name); }, function () {}).then(function () { tm.done = true; doneOne(); });
                FP.store.addonsNow().then(function (addons) {
                    if (stopped) return;
                    // os addons da conta (o Cinemeta só sabe inglês) recebem os mesmos termos
                    cats = [].concat.apply([], searchCatalogs(addons).map(function (c) { return t0.map(function (t) { return Object.assign({ q: t }, c); }); })); got = cats.map(function () { return undefined; });
                    left += cats.length; doneOne();
                    cats.forEach(function (c, i) {
                        var ctl = typeof AbortController === 'function' ? new AbortController() : null; if (ctl) ctls.push(ctl);
                        function page(skip) { return FP.fetch(catUrl(c, c.q, skip), { signal: ctl ? ctl.signal : undefined, timeout: 10000 }).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.json(); }).then(function (d) { return ((d && d.metas) || []).filter(function (m) { return m && m.id; }); }); }
                        page(0).then(function (l) { got[i] = l; return l; }, function () { got[i] = null; return null; })
                            .then(function (l) {
                                // 2.ª página (o Cinemeta devolve ~20 por pedido): só se a 1.ª veio cheia e o catálogo aceita skip
                                if (stopped || !c.skip || !l || l.length < 15) return;
                                return page(l.length).then(function (l2) { if (!stopped) got[i] = got[i].concat(l2.slice(0, 40)); }, function () {});
                            }).then(doneOne, doneOne);
                    });
                }, function () { got = []; cats = []; doneOne(); });
            }
        }

        if (!q.trim()) idle(); else run();
        // shown: no telemóvel, ao voltar de uma ficha com resultados, o teclado não abre por cima deles
        return { el: page, destroy: function () { alive = false; cancel(); vis.stop(); }, shown: function () { var i = FP.searchInput; if (i) { if (i.value !== q) i.value = q; if (!q || !(w.matchMedia && w.matchMedia('(pointer: coarse)').matches)) { try { i.focus(); } catch (e) {} } } } };
    });
})(window);
