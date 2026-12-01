import json, os, sys, time
sys.path.insert(0, os.path.dirname(__file__))
import mocks

BASE = os.environ.get("BASE", "http://localhost:8099")
UA_MAC = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15 GabiFlixApp/mac/1.0"
UA_AND = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36 GabiFlixApp/android/1.0"
UA_WEB = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
PROFILES = {"phone": dict(viewport={"width": 412, "height": 915}, user_agent=UA_AND, device_scale_factor=2, is_mobile=True, has_touch=True),
            "mac": dict(viewport={"width": 1440, "height": 900}, user_agent=UA_MAC, device_scale_factor=1),
            "browser": dict(viewport={"width": 1280, "height": 800}, user_agent=UA_WEB, device_scale_factor=1)}
NATIVE_JS = """window.__native=[];window.GabiFlixNative={playSession:function(){window.__native.push({m:'playSession',a:[].slice.call(arguments)})},
 playSessionX:function(){window.__native.push({m:'playSessionX',a:[].slice.call(arguments)})},version:function(){return 5}};"""

def new_ctx(browser, prof, native=True, st=None, sw_block=False):
    kw = dict(PROFILES[prof]); kw["locale"] = "pt-PT"
    if sw_block: kw["service_workers"] = "block"
    ctx = browser.new_context(**kw)
    if native and prof != "browser": ctx.add_init_script(NATIVE_JS)
    st = st or mocks.State()
    mocks.install(ctx, st)
    return ctx, st

def collect_errors(page, errs):
    page.on("pageerror", lambda e: errs.append("pageerror: " + str(e)[:200]))
    page.on("console", lambda m: errs.append("console: " + m.text[:200]) if m.type == "error" and "Failed to load resource" not in m.text and "net::ERR" not in m.text else None)

def old_login(page, st):
    """a app atual (Stremio Web) com sessão iniciada e biblioteca simulada"""
    page.goto(BASE + "/index.html", wait_until="load"); page.wait_for_timeout(3500)
    items = st.lib
    page.evaluate("""([user, items, addons]) => {
        const prof = JSON.parse(localStorage.getItem('profile'));
        prof.auth = { key: 'fake-auth-key', user }; prof.addons = addons;
        localStorage.setItem('profile', JSON.stringify(prof));
        const m = {}; items.forEach(i => m[i._id] = i);
        localStorage.setItem('library', JSON.stringify({ uid: user._id, items: m }));
        localStorage.setItem('library_recent', JSON.stringify({ uid: user._id, items: m }));
    }""", [mocks.USER, items, mocks.ADDONS])
    # WebKit: o core pode regravar o perfil (sem sessão) ao sair da página; reaplica a sessão antes do app arrancar em cada carregamento
    page.add_init_script("(function(){try{var u=%s,it=%s,ad=%s;var raw=localStorage.getItem('profile');if(!raw)return;var p=JSON.parse(raw);p.auth={key:'fake-auth-key',user:u};p.addons=ad;localStorage.setItem('profile',JSON.stringify(p));var m={};it.forEach(function(i){m[i._id]=i});var l=JSON.stringify({uid:u._id,items:m});localStorage.setItem('library',l);localStorage.setItem('library_recent',l);}catch(e){}})()" % (json.dumps(mocks.USER), json.dumps(items), json.dumps(mocks.ADDONS)))
