# entradas (dados inventados) dos casos; as saídas esperadas vêm da implementação Java da TV (SourceItem.java), ver gerar.py
STREAMS = [
 ("torrentio-4k-dv", "[RD+] Torrentio 4k DV | HDR", "Filme.2026.2160p.WEB-DL.DV.HDR10.DDP5.1.Atmos.x265-GRP\n👤 120 💾 18.4 GB ⚙️ ThePirateBay\nPortuguese / English"),
 ("torrentio-1080-tb-download", "[TB download] Torrentio 1080p", "Filme.2026.1080p.BluRay.x264-GRP\n👤 5 💾 8.7 GB ⚙️ 1337x"),
 ("torrentio-720-rd-download-mb", "[RD download] Torrentio 720p", "Filme.720p.WEBRip\n💾 900 MB"),
 ("torrentsdb-rd-1080-legendas", "TorrentsDB RD+ 1080p", "Filme 2026 1080p WEBRip x265 AAC 2.0 Legendas PT\n💾 2.3 GB"),
 ("torrentsdb-tb-4k-hdr", "TorrentsDB TB⚡ 4K", "Filme.2160p.HDR.WEB-DL.DDP5.1\n💾 14,2 GB"),
 ("comet-rd-remux", "[RD⚡] Comet 4k", "📄 Filme.2026.2160p.REMUX.HEVC.HDR.TrueHD.Atmos.7.1\n💾 52.8 GB 👤 9 🔎 torrentio\n🇵🇹"),
 ("comet-tb-1080-baixar", "[TB⬇️] Comet 1080p", "Filme.1080p.WEB-DL.DD5.1\n💾 3.6 GB"),
 ("comet-sem-servico-4k", "Comet 4K", "Filme.2160p.WEB\n💾 9.9 GB"),
 ("nome-real-debrid", "Real-Debrid 1080p", "x"),
 ("descricao-torbox", "Addon", "TorBox cached 720p"),
 ("rd-no-inicio", "RD Addon 1080p", "x"),
 ("2-tb-nao-e-torbox", "Addon 2 TB 1080p", "Filme 2 TB"),
 ("sdr-nao-e-sd", "A", "Filme SDR HDR10"),
 ("480p-e-sd", "A", "Filme 480p"),
 ("uhd-bluray", "A", "Filme UHD BluRay"),
 ("hdrip-nao-e-hdr", "A", "Filme HDRip 1080p"),
 ("remux-enorme", "[RD+] A 4k", "F.2160p.REMUX.DV.HDR.TrueHD.Atmos.7.1\n💾 52 GB"),
 ("web-4k-razoavel", "[RD+] B 4k", "F.2160p.WEB-DL.HDR10.DDP5.1\n💾 18 GB"),
 ("web-4k-a-preparar", "[RD download] C 4k", "F.2160p.WEB-DL.DV.HDR.Atmos.7.1\n💾 20 GB"),
 ("full-1080-4gb", "[RD+] D 1080p", "F.1080p.WEB-DL\n💾 4 GB"),
 ("hdr-1080", "[RD+] E 1080p", "F.1080p.WEB-DL.HDR.DDP5.1\n💾 6 GB"),
 ("sdr-1080", "[RD+] F 1080p", "F.1080p.WEB-DL.AAC2.0\n💾 3 GB"),
 ("empate-6gb", "[RD+] G 1080p", "F.1080p.WEB-DL.DDP5.1\n💾 6 GB"),
 ("empate-3gb", "[RD+] H 1080p", "F.1080p.WEB-DL.DDP5.1\n💾 3 GB"),
 ("sem-nada", "Fonte", ""),
 ("so-720-pequeno", "[TB+] X 720p", "F.720p.HDTV\n💾 300 MB"),
 ("legendas-antes-pt", "[RD+] Y 1080p", "F.1080p.WEB-DL PT legendado\nSubs PT-BR"),
 ("dublado-av1", "[TB⚡] Z 1080p", "F.1080p.AV1 Dublado DTS\n💾 1,1 GB"),
 ("alldebrid-nome", "Addon 1080p", "Ligado via AllDebrid\n💾 5,05 GB"),
 ("acento-maiusculo", "Addon", "Filme ÉUHD 1080p ÉWEB DTS.ÉDTS"),
 ("tamanho-meio", "[RD+] M 1080p", "F.1080p.WEB-DL\n💾 4.45 GB"),
]
BEST = [   # listas de ids; a melhor esperada vem do Java
 ["remux-enorme", "web-4k-a-preparar", "full-1080-4gb", "web-4k-razoavel"],
 ["remux-enorme", "web-4k-a-preparar", "full-1080-4gb"],
 ["hdr-1080", "sdr-1080"], ["sdr-1080", "hdr-1080"],
 ["empate-6gb", "empate-3gb"], ["empate-3gb", "empate-6gb"],
 ["torrentio-1080-tb-download", "comet-tb-1080-baixar"],
 ["torrentio-4k-dv", "torrentsdb-tb-4k-hdr", "comet-rd-remux", "comet-sem-servico-4k", "torrentio-1080-tb-download", "torrentsdb-rd-1080-legendas", "so-720-pequeno", "480p-e-sd", "sem-nada"],
 [],
]
SIZES = [0, -1, 0.001, 0.5, 0.8789, 0.9999, 1, 1.04, 1.05, 1.45, 4.25, 4.5, 4.45, 18, 18.4, 52.8, 99.95, 100]

# ---------- cenário das provas de ecrã (Playwright): três addons de mentira que respondem um de cada vez ----------
# (id, nome, descrição). Só dados inventados; os endereços de reprodução são https://cdn.test/<id>.mkv
SCENARIO = {
 "Torrentio": [
  ("sc-t-1080-a", "[RD+] Torrentio 1080p", "Filme.2026.1080p.WEB-DL.DDP5.1.x264 Legendas PT\n💾 4.1 GB ⚙️ ThePirateBay"),
  ("sc-t-1080-b", "[RD+] Torrentio 1080p", "Filme.2026.1080p.WEBRip.x265.AAC2.0\n💾 2.3 GB"),
  ("sc-t-1080-prep", "[RD download] Torrentio 1080p", "Filme.2026.1080p.WEB-DL.DD5.1\n💾 3.6 GB"),
  ("sc-t-720", "[RD+] Torrentio 720p", "Filme.2026.720p.WEBRip.AAC2.0\n💾 1.2 GB"),
 ],
 "TorrentsDB": [
  ("sc-d-4k-hdr", "TorrentsDB TB⚡ 4K", "Filme.2160p.HDR.WEB-DL.DDP5.1\n💾 14,2 GB"),
  ("sc-d-4k-prep", "TorrentsDB [TB download] 4K", "Filme.2160p.WEB-DL.HDR10.DDP5.1\n💾 21 GB"),
  ("sc-d-1080-bluray", "TorrentsDB TB⚡ 1080p", "Filme.2026.1080p.BluRay.x264.DTS\n💾 8.7 GB"),
  ("sc-d-1080-ptbr", "TorrentsDB TB⚡ 1080p", "Filme 2026 1080p WEB-DL PT-BR DDP5.1\n💾 5.2 GB"),
  ("sc-d-720", "TorrentsDB TB⚡ 720p", "Filme.2026.720p.HDTV\n💾 0.9 GB"),
 ],
 "Comet": [
  ("sc-c-4k-dv", "[RD⚡] Comet 4k", "📄 Filme.2026.2160p.WEB-DL.DV.HDR10.Atmos.7.1.x265\n💾 22.0 GB 👤 9 🇵🇹"),
  ("sc-c-4k-remux", "[RD⚡] Comet 4k", "📄 Filme.2026.2160p.REMUX.HEVC.HDR.TrueHD.Atmos.7.1\n💾 52.8 GB 🇬🇧"),
  ("sc-c-1080", "[RD⚡] Comet 1080p", "Filme.1080p.WEB-DL.DD5.1\n💾 3.0 GB"),
  ("sc-c-1080-hdr", "[RD⚡] Comet 1080p", "Filme.1080p.BluRay.HDR.DDP5.1\n💾 12 GB"),
  ("sc-c-480", "[RD⚡] Comet", "Filme.480p.DVDRip\n💾 700 MB"),
 ],
}
SCENARIO_TORRENT = ("sc-t-torrent", "Torrentio\n4k", "Filme.2026.2160p\n💾 20 GB")   # só infoHash: não toca e não aparece
SCENARIO_STAGES = [["Torrentio"], ["Torrentio", "TorrentsDB"], ["Torrentio", "TorrentsDB", "Comet"]]   # o que já chegou em cada etapa
STREAMS += [s for l in SCENARIO.values() for s in l]
for _st in SCENARIO_STAGES:
    BEST.append([s[0] for a in _st for s in SCENARIO[a]])
