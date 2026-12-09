import Foundation

var fails = 0
func check<T: Equatable>(_ what: String, _ got: T, _ want: T) {
    if got == want { print("ok    \(what): \(got)") } else { print("FALHA \(what): obtido \(got), esperado \(want)"); fails += 1 }
}

// identificadores de vídeo: só letras, números, _ e - (6 a 20); o resto nunca chega ao JavaScript nem ao endereço
check("id normal", TrailerLogic.validId("aqz-KE-bpKQ"), true)
check("id com _", TrailerLogic.validId("abc_123XYZ"), true)
check("id curto", TrailerLogic.validId("abc"), false)
check("id vazio", TrailerLogic.validId(""), false)
check("id com aspas", TrailerLogic.validId("abc'def123"), false)
check("id com espaço", TrailerLogic.validId("abc def123"), false)
check("id com barra", TrailerLogic.validId("abc/def123"), false)
check("id com <", TrailerLogic.validId("abc<script>"), false)
check("id comprido demais", TrailerLogic.validId(String(repeating: "a", count: 21)), false)
check("endereço do YouTube", TrailerLogic.youtubeURL("aqz-KE-bpKQ")?.absoluteString ?? "", "https://www.youtube.com/watch?v=aqz-KE-bpKQ")
check("endereço de id inválido", TrailerLogic.youtubeURL("x'y") == nil, true)

// a página do player: base = o site da app (nunca o YouTube), sem host especial, API do YouTube, sem janelas novas nem ligações
let html = TrailerLogic.page(id: "aqz-KE-bpKQ", base: TrailerLogic.defaultBase, api: TrailerLogic.defaultApi)
check("origin é o site da app (sem barra final)", html.contains("origin:'https://gabrielxyz404.github.io/FramePlay'"), true)
check("origin NÃO é o YouTube", html.contains("origin:'https://www.youtube.com"), false)
check("usa a IFrame API do YouTube", html.contains("src='https://www.youtube.com/iframe_api'"), true)
check("sem controlos do YouTube", html.contains("controls:0"), true)
check("sem legendas do YouTube", html.contains("cc_load_policy:0"), true)
check("arranque automático", html.contains("autoplay:1"), true)
check("o id está no player", html.contains("videoId:'aqz-KE-bpKQ'"), true)
check("fala com a app pela mensagem gft", html.contains("messageHandlers.gft.postMessage"), true)
check("não abre janelas", html.contains("window.open"), false)
check("erro da API chega à app", html.contains("onError:function(e){gfErr(e.data)}"), true)
check("mensagens de erro do iframe ficam no registo de diagnóstico", html.contains("gfPost('log'"), true)
check("falha a carregar a API chega à app", html.contains("onerror='gfErr(-1)'"), true)
check("origin com barra final é normalizada", TrailerLogic.origin(ofBase: "http://127.0.0.1:8766/"), "http://127.0.0.1:8766")
check("origin sem barra fica igual", TrailerLogic.origin(ofBase: "http://127.0.0.1:8766"), "http://127.0.0.1:8766")
let evil = TrailerLogic.page(id: "aqz-KE-bpKQ", base: "https://x.test/", api: "https://a.test/x'+alert(1)+'.js")
check("aspas num endereço não saem do texto JS", evil.contains("x'+alert(1)+'.js"), false)
check("aspas escapadas", evil.contains("x\\'+alert(1)+\\'.js"), true)

// teclas
check("Esc fecha", TrailerLogic.key(for: 53) == .close, true)
check("Espaço pausa", TrailerLogic.key(for: 49) == .toggle, true)
check("← recua", TrailerLogic.key(for: 123) == .back, true)
check("→ avança", TrailerLogic.key(for: 124) == .forward, true)
check("F ecrã inteiro", TrailerLogic.key(for: 3) == .fullscreen, true)
check("outra tecla passa", TrailerLogic.key(for: 0) == .none, true)
check("Enter passa", TrailerLogic.key(for: 36) == .none, true)

// tempo e progresso
check("0:00", TrailerLogic.fmt(0), "0:00")
check("1:05", TrailerLogic.fmt(65.9), "1:05")
check("1:00:00", TrailerLogic.fmt(3600), "1:00:00")
check("negativo", TrailerLogic.fmt(-5), "0:00")
check("NaN", TrailerLogic.fmt(Double.nan), "0:00")
check("progresso a meio", TrailerLogic.progress(cur: 50, dur: 100), 0.5)
check("progresso sem duração", TrailerLogic.progress(cur: 50, dur: 0), 0)
check("progresso nunca passa de 1", TrailerLogic.progress(cur: 150, dur: 100), 1)

// mensagem quando o vídeo não pode ser embebido
check("título da mensagem", TrailerLogic.unavailableTitle, "Este trailer não pode ser visto aqui")

if fails > 0 { print("\(fails) falha(s)"); exit(1) }
print("tudo certo")
