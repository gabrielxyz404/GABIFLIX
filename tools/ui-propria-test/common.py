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

def new_ctx(browser, prof, native=True, st=None, sw_block=True):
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
