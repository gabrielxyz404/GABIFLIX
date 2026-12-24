"""Página de serviço «sem ar de IA» no telemóvel (v-service.js, fim de css/service.css): destaque sem caixa de vidro (texto sobre a imagem), um botão principal branco,
rótulo «N.º 1 em …» (um facto), fundo neutro, Top 10 só com o n.º 1 a vermelho, sem desfoque nem canvas; no Mac (D1, D11) o mesmo, com o seu próprio desenho (is-flatm).
Uso: ENGINE=chromium|webkit OUT=/tmp/out BASE=http://localhost:8099 python3 servico_nova.py"""
import os, sys
from playwright.sync_api import sync_playwright
from common import new_ctx, collect_errors, BASE
ENGINE = os.environ.get("ENGINE", "chromium")
AUTH = "localStorage.setItem('fp.auth2', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}));localStorage.setItem('fp.auth', JSON.stringify({key:'fake-auth-key',email:'tester@example.com'}))"
res = []
BG = {"netflix": ("rgb(11, 4, 5)", "rgb(255, 90, 98)"), "disney": ("rgb(7, 16, 42)", "rgb(124, 192, 255)")}   # fundo e cor do número do Top 10 (css/servico-a.css)
def check(n, ok, info=""):
    res.append(bool(ok)); print(("OK   " if ok else "FALHA"), n, str(info)[:300], flush=True)
M = """(function(){var q=function(s){return document.querySelector(s)},cs=function(e){return e?getComputedStyle(e):null};
 var inner=q('.fp-hero-inner'),nums=[].slice.call(document.querySelectorAll('.fp-top10-num')),bf=[];
 [].forEach.call(document.querySelectorAll('.fp-svcpage, .fp-svcpage *'),function(e){var s=cs(e),v=s.backdropFilter||s.webkitBackdropFilter;if(v&&v!=='none')bf.push(e.className)});
 return {tag:q('.fp-hero-tag')&&q('.fp-hero-tag').textContent,badge:!!q('.fp-hero-badge'),meta:q('.fp-hero-meta')&&q('.fp-hero-meta').textContent,flat:!!(inner&&inner.classList.contains('is-flat')),flatm:!!(inner&&inner.classList.contains('is-flatm')),innerBf:inner&&(cs(inner).backdropFilter||cs(inner).webkitBackdropFilter),
  innerBg:inner&&cs(inner).backgroundColor,innerBorder:inner&&cs(inner).borderTopWidth,canvas:!!q('.fp-hero-glass'),
  info:q('.fp-hero-btn.is-info')&&cs(q('.fp-hero-btn.is-info')).display,primary:q('.fp-hero-btn.is-primary')&&cs(q('.fp-hero-btn.is-primary')).backgroundColor,
  later:q('.fp-hero-btn.is-later')&&q('.fp-hero-btn.is-later').textContent.trim(),
  n1:nums[0]&&cs(nums[0]).color,n2:nums[1]&&cs(nums[1]).color,nclip:nums[1]&&cs(nums[1]).backgroundClip,bf:bf,sx:document.documentElement.scrollWidth-innerWidth,
  title:q('.fp-hero-title')&&cs(q('.fp-hero-title')).textTransform,htmlBg:cs(document.documentElement).backgroundColor,tint:(function(){var a=getComputedStyle(document.body,'::after');return a.backgroundImage.indexOf('linear-gradient')>=0&&parseFloat(a.height)<=600&&a.position==='absolute'})()}})()"""
with sync_playwright() as p:
    b = getattr(p, ENGINE).launch()
    for prof in ("phone", "mac"):
        ctx, st = new_ctx(b, prof); ctx.add_init_script(AUTH); pg = ctx.new_page(); errs = []; collect_errors(pg, errs)
        for sv in ("netflix", "disney"):
            pg.goto(f"{BASE}/ui/index.html#/servico/{sv}"); pg.wait_for_selector(".fp-hero-title", timeout=25000); pg.wait_for_selector(".fp-top10-num", timeout=25000); pg.wait_for_timeout(1200)
            m = pg.evaluate(M); t = f"{prof} {sv}"
            if prof == "phone":
                check(f"{t}: destaque sem caixa de vidro (transparente, sem borda, sem canvas)", m["flat"] and m["innerBg"] == "rgba(0, 0, 0, 0)" and m["innerBorder"] == "0px" and not m["canvas"], [m["flat"], m["innerBg"], m["innerBorder"], m["canvas"]])
                check(f"{t}: rótulo em frase normal («N.º 1 em …» quando o destaque vem do Top 10, senão «Em destaque») e sem etiqueta Filme/Série em caixa", ((m["tag"] or "").startswith("N.º 1 em") or m["tag"] == "Em destaque") and not m["badge"], [m["tag"], m["badge"]])
                check(f"{t}: metadados «Tipo · ano»", (m["meta"] or "").split(" · ")[0] in ("Filme", "Série"), m["meta"])
                check(f"{t}: um botão principal branco, «Mais tarde» com texto, sem «i»", m["primary"] in ("rgb(244, 244, 246)", "rgb(255, 255, 255)") and "Mais tarde" in (m["later"] or "") and m["info"] == "none", [m["primary"], m["later"], m["info"]])
                check(f"{t}: Top 10 com os números lisos na cor do serviço", m["n1"] == BG[sv][1] and m["n2"] == BG[sv][1] and m["nclip"] != "text", [m["n1"], m["n2"], m["nclip"]])
                check(f"{t}: fundo do serviço, sem desfoque, sem rolagem lateral", m["htmlBg"] == BG[sv][0] and m["bf"] == [] and m["sx"] <= 0, [m["htmlBg"], m["bf"], m["sx"]])
            else:
                check(f"{t}: Mac (D1): destaque sem caixa de vidro (is-flatm, fundo sem película, sem desfoque, sem canvas, sem etiqueta Filme/Série)", m["flatm"] and not m["flat"] and m["innerBf"] in (None, "none") and not m["canvas"] and not m["badge"] and m["innerBorder"] == "0px", [m["flatm"], m["innerBf"], m["canvas"], m["badge"], m["innerBorder"]])
                check(f"{t}: Mac: rótulo «N.º 1 em …» ou «Em destaque», meta «Tipo · ano», botão principal branco, «Mais tarde» com texto e sem «i»", ((m["tag"] or "").startswith("N.º 1 em") or m["tag"] == "Em destaque") and (m["meta"] or "").split(" · ")[0] in ("Filme", "Série") and m["primary"] in ("rgb(244, 244, 246)", "rgb(255, 255, 255)") and "Mais tarde" in (m["later"] or "") and m["info"] == "none", [m["tag"], m["meta"], m["primary"], m["later"], m["info"]])
                check(f"{t}: Mac (D11): fundo do serviço (a imagem de lado a lado cobre o topo) e sem rolagem lateral", m["htmlBg"] == BG[sv][0] and m["sx"] <= 0, [m["htmlBg"], m["sx"], m["tint"]])
        check(f"{prof}: 0 erros na consola", not errs, errs[:2]); ctx.close()
    b.close()
print("\nresultado:", sum(res), "de", len(res)); sys.exit(0 if all(res) else 1)
