import Foundation

/// Lógica do trailer dentro da app (sem AppKit, para poder ser testada à parte). Faz o mesmo que a TvTrailerActivity da TV: a IFrame Player API do YouTube
/// numa página cujo endereço base é o do site da app (NUNCA o do próprio YouTube: sem isso o YouTube responde com os erros 152/153 de "configuração do player"),
/// sem controlos do YouTube, sem legendas, com arranque automático.
enum TrailerLogic {
    /// endereço base da página do player (o site da app) e o da IFrame API; os testes automáticos trocam-nos por um servidor local
    static let defaultBase = "https://gabrielxyz404.github.io/FramePlay/"
    static let defaultApi = "https://www.youtube.com/iframe_api"
    /// tempo até o vídeo começar (mais folga se já estiver a carregar), como na TV
    static let startTimeout: TimeInterval = 8
    static let startTimeoutBuffering: TimeInterval = 15
    static let seekSeconds: Double = 10
    static let barSeconds: TimeInterval = 3

    /// identificador de vídeo do YouTube válido (letras, números, _ e -)
    static func validId(_ s: String) -> Bool {
        let n = s.utf8.count
        guard n >= 6 && n <= 20 else { return false }
        return s.unicodeScalars.allSatisfy { c in
            (c.value >= 48 && c.value <= 57) || (c.value >= 65 && c.value <= 90) || (c.value >= 97 && c.value <= 122) || c == "_" || c == "-"
        }
    }

    /// o endereço do vídeo no YouTube, só para o botão explícito "Abrir no YouTube"
    static func youtubeURL(_ id: String) -> URL? {
        guard validId(id) else { return nil }
        return URL(string: "https://www.youtube.com/watch?v=" + id)
    }

    /// origem (sem a barra final) que se passa ao YouTube em `origin`
    static func origin(ofBase base: String) -> String {
        base.hasSuffix("/") ? String(base.dropLast()) : base
    }

    /// só aspas simples e barras são perigosas dentro de um texto JavaScript entre aspas simples; os endereços dos testes não as têm
    static func jsQuote(_ s: String) -> String {
        var out = ""
        for c in s.unicodeScalars {
            switch c {
            case "\\": out += "\\\\"
            case "'": out += "\\'"
            case "\n", "\r", "<": out += "\\u" + String(format: "%04x", c.value)
            default: out.unicodeScalars.append(c)
            }
        }
        return out
    }

    /// a página que contém o player. Conta ao Swift (mensagens "gft"): ready, state, error, time. Comandos que o Swift lhe manda: gfSeek(d), gfToggle(), gfPlay(), gfPause()
    static func page(id: String, base: String, api: String) -> String {
        let orig = jsQuote(origin(ofBase: base))
        let src = jsQuote(api)
        let vid = jsQuote(id)
        let parts: [String] = [
            "<!doctype html><html><head><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>",
            "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe,#p{position:fixed;left:0;top:0;width:100%;height:100%;border:0;background:#000}</style></head>",
            "<body><div id=p></div><script>",
            "var P,T=0;",
            "function gfPost(t,a,b){try{window.webkit.messageHandlers.gft.postMessage({t:t,a:a,b:b})}catch(e){}}",
            "function gfErr(c){gfPost('error',c,0)}",
            "window.addEventListener('message',function(m){try{var s=typeof m.data==='string'?m.data:JSON.stringify(m.data);if(s&&/rror|onReady|initialDelivery/.test(s))gfPost('log',s.slice(0,240),0)}catch(x){}});",
            "function onYouTubeIframeAPIReady(){try{P=new YT.Player('p',{width:'100%',height:'100%',videoId:'\(vid)',",
            "playerVars:{autoplay:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,cc_load_policy:0,rel:0,modestbranding:1,playsinline:1,enablejsapi:1,origin:'\(orig)'},",
            "events:{onReady:function(e){try{e.target.unloadModule('captions');e.target.unloadModule('cc')}catch(x){}try{e.target.setPlaybackQuality('hd1080')}catch(x){}gfPost('ready',0,0);e.target.playVideo()},",
            "onStateChange:function(e){gfPost('state',e.data,0)},onError:function(e){gfErr(e.data)}}});",
            "T=setInterval(function(){try{if(P&&P.getCurrentTime){gfPost('time',P.getCurrentTime()||0,P.getDuration()||0)}}catch(x){}},500)}catch(x){gfErr(-2)}}",
            "function gfSeek(d){try{var t=P.getCurrentTime()+d,m=P.getDuration();if(m>1)t=Math.min(t,m-1);P.seekTo(Math.max(0,t),true)}catch(x){}}",
            "function gfToggle(){try{var s=P.getPlayerState();if(s==1||s==3)P.pauseVideo();else P.playVideo()}catch(x){}}",
            "function gfPlay(){try{P.playVideo()}catch(x){}}function gfPause(){try{P.pauseVideo()}catch(x){}}",
            "</script><script src='\(src)' onerror='gfErr(-1)'></script></body></html>",
        ]
        return parts.joined()
    }

    /// o que o player conta quando falha. Qualquer código de erro (100, 101, 150, 152, 153, 2, 5...) ou o tempo esgotado dá a mesma mensagem dentro da app.
    static let unavailableTitle = "Este trailer não pode ser visto aqui"
    static let unavailableDetail = "O YouTube não deixa este vídeo tocar dentro de outras apps."

    /// m:ss ou h:mm:ss
    static func fmt(_ sec: Double) -> String {
        let s = Int(max(0, sec.isFinite ? sec : 0))
        if s >= 3600 { return String(format: "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60) }
        return String(format: "%d:%02d", s / 60, s % 60)
    }

    /// teclas (códigos do macOS) que o trailer trata; o resto passa
    enum Key { case close, toggle, back, forward, fullscreen, none }
    static func key(for code: UInt16) -> Key {
        switch code {
        case 53: return .close          // Esc
        case 49: return .toggle         // Espaço
        case 123: return .back          // ←
        case 124: return .forward       // →
        case 3: return .fullscreen      // F
        default: return .none
        }
    }

    /// fração (0...1) do progresso para a linha vermelha
    static func progress(cur: Double, dur: Double) -> Double {
        guard dur > 0, cur.isFinite, dur.isFinite else { return 0 }
        return min(1, max(0, cur / dur))
    }
}
