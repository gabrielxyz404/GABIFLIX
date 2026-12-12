#!/bin/bash
# Monta o FramePlay.app para Mac (Apple Silicon) — roda no GitHub Actions (macOS).
set -euo pipefail
cd "$(dirname "$0")"
# versão de marketing (a que o utilizador vê): VERSAO (na raiz do repositório, partilhada com celular e TV); FRAMEPLAY_VERSION só nos testes de CI. O build (interno) é o número do run.
VERSION="${FRAMEPLAY_VERSION:-$(tr -d '[:space:]' < ../VERSAO)}"
BUILD="${FRAMEPLAY_BUILD:-1}"
WORK="$PWD/build"
rm -rf "$WORK"; mkdir -p "$WORK"

# 1) VLCKit (o VLC para apps de Mac), da mesma fonte que o CocoaPods usa
# versão fixa (a medida e testada: 3.7.3); sobrepõe-se com FRAMEPLAY_VLCKIT só para experimentar outra. Sem isto, uma versão nova do VLCKit entrava no app sem teste.
VER="${FRAMEPLAY_VLCKIT:-3.7.3}"
echo "VLCKit $VER"
SPEC=$(curl -fsSL "https://cdn.cocoapods.org/Specs/5/f/4/VLCKit/$VER/VLCKit.podspec.json")
SRC=$(echo "$SPEC" | python3 -c 'import json,sys; print(json.load(sys.stdin)["source"]["http"])')
echo "baixando $SRC"
curl -fsSL "$SRC" -o "$WORK/vlckit.archive"
mkdir -p "$WORK/vlckit"
case "$SRC" in
  *.zip) unzip -q "$WORK/vlckit.archive" -d "$WORK/vlckit" ;;
  *) tar -xf "$WORK/vlckit.archive" -C "$WORK/vlckit" ;;
esac
FW=$(find "$WORK/vlckit" -type d -name 'VLCKit.framework' -path '*macos*' | head -1)
[ -z "$FW" ] && FW=$(find "$WORK/vlckit" -type d -name 'VLCKit.framework' | head -1)
echo "framework: $FW"
ls "$FW"
mkdir -p "$WORK/fw"
cp -R "$FW" "$WORK/fw/"
FW="$WORK/fw/VLCKit.framework"
# módulo para o Swift enxergar o VLCKit, se não vier pronto
if [ ! -f "$FW/Modules/module.modulemap" ]; then
  mkdir -p "$FW/Modules"
  printf 'framework module VLCKit {\n  umbrella header "VLCKit.h"\n  export *\n  module * { export * }\n}\n' > "$FW/Modules/module.modulemap"
fi
echo "VLCKit antes de cortar:"; lipo -info "$FW/VLCKit" || true
# a app só corre na arquitetura do alvo (arm64 por omissão): se o VLCKit vier universal, deixa só essa parte (metade do binário é código para outro processador).
# Corta todos os ficheiros Mach-O "fat" da framework que tenham essa arquitetura; os que não a têm ficam como estão.
THIN_ARCH="${FRAMEPLAY_ARCH:-arm64}"
if [ "${FRAMEPLAY_NO_THIN:-0}" != "1" ]; then
  while IFS= read -r -d '' f; do
    [ -L "$f" ] && continue
    if lipo -info "$f" 2>/dev/null | grep -q "^Architectures in the fat file" && lipo -archs "$f" 2>/dev/null | tr ' ' '\n' | grep -qx "$THIN_ARCH"; then
      lipo -thin "$THIN_ARCH" "$f" -output "$f.thin" && mv "$f.thin" "$f" && echo "cortado para $THIN_ARCH: ${f#$FW/}"
    fi
  done < <(find "$FW" -type f -print0)
fi
echo "VLCKit depois de cortar:"; lipo -info "$FW/VLCKit" || true

# 1b) ONNX Runtime (oficial da Microsoft, pelo SwiftPM só para baixar) para o VAD Silero da sincronização pelo áudio.
# O app NÃO liga o ONNX Runtime na compilação: carrega com dlopen; se faltar ou não abrir, usa o VAD por DSP.
ARCH="${FRAMEPLAY_ARCH:-arm64}"
ORT_OK=0
ORT_FW=""
if [ "${FRAMEPLAY_NO_ORT:-0}" != "1" ]; then
  for TRY in 1 2 3 4; do   # o download pode falhar de vez em quando (rede do GitHub): tenta de novo
    ORT_FW=$(./ort/fetch.sh "$WORK" "$ARCH" | tail -1 || true)
    if [ -n "$ORT_FW" ] && [ -d "$ORT_FW" ]; then ORT_OK=1; break; fi
    echo "onnxruntime: tentativa $TRY falhou" >&2; sleep 20
  done
  if [ "$ORT_OK" != "1" ]; then
    echo "::warning::sem o onnxruntime: o app usa o VAD por DSP"
    if [ "${FRAMEPLAY_REQUIRE_ORT:-0}" = "1" ]; then echo "::error::onnxruntime obrigatório e não baixou"; exit 1; fi
  fi
fi
echo "ORT_OK=$ORT_OK"

# 1c) pequeno ajudante em Objective-C: apanha a exceção do VLCKit ao pedir uma fotografia sem saída de vídeo (ver shim/trycatch.m)
clang -c -fobjc-arc -O2 -target "${FRAMEPLAY_ARCH:-arm64}-apple-macos11.0" shim/trycatch.m -o "$WORK/trycatch.o"

# 2) compila o app
SWIFT_COMMON=(-O -target "$ARCH-apple-macos11.0"
  -F "$WORK/fw" -framework VLCKit -framework WebKit -framework Cocoa -framework IOKit -framework SwiftUI
  # tradução no aparelho: o framework Translation (macOS 15+) liga-se FRACO (weak): num macOS mais velho o app abre na mesma e a tradução fica desligada com uma mensagem.
  # O autolink do Swift (`import Translation`) é forte, por isso desliga-se e liga-se à mão.
  -Xfrontend -disable-autolink-framework -Xfrontend Translation -Xlinker -weak_framework -Xlinker Translation
  -Xlinker -rpath -Xlinker @executable_path/../Frameworks)
SWIFT_SRCS=(Sources/*.swift Sources/AudioSync/*.swift "$WORK/trycatch.o")
if [ "$ORT_OK" = "1" ]; then
  if ! swiftc "${SWIFT_COMMON[@]}" -import-objc-header ort/ort_bridge.h -Xcc -I"$ORT_FW/Headers" "${SWIFT_SRCS[@]}" -o "$WORK/FramePlay"; then
    echo "::warning::não compilou com o onnxruntime: refazendo sem ele (VAD por DSP)"
    ORT_OK=0
  fi
fi
if [ "$ORT_OK" != "1" ]; then
  swiftc "${SWIFT_COMMON[@]}" -D FP_NO_ORT "${SWIFT_SRCS[@]}" -o "$WORK/FramePlay"
fi

# 3) monta o pacote .app
APP="$WORK/FramePlay.app"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Frameworks" "$APP/Contents/Resources"
cp "$WORK/FramePlay" "$APP/Contents/MacOS/FramePlay"
cp -R "$FW" "$APP/Contents/Frameworks/"
if [ "$ORT_OK" = "1" ]; then
  cp -R "$ORT_FW" "$APP/Contents/Frameworks/"
  cp ../android/app/src/main/assets/silero_vad.onnx "$APP/Contents/Resources/silero_vad.onnx"
  du -sh "$APP/Contents/Frameworks/onnxruntime.framework" "$APP/Contents/Resources/silero_vad.onnx"
fi
sed -e "s/__VERSION__/$VERSION/" -e "s/__BUILD__/$BUILD/" Info.plist > "$APP/Contents/Info.plist"
# textos de cada língua (Definições > Idioma): <lang>.lproj/Localizable.strings gerado por tools/idiomas/gerar.py; o português é o próprio texto do código
for L in en es fr de; do mkdir -p "$APP/Contents/Resources/$L.lproj"; cp "Resources/$L.lproj/Localizable.strings" "$APP/Contents/Resources/$L.lproj/"; done
# destino privado dos relatórios (opcional; sem isto vale o tópico antigo): ver tools/relatorios/LEIAME.md
if [ -n "${FRAMEPLAY_REPORT_URL:-}" ]; then
  /usr/libexec/PlistBuddy -c "Add :FPReportURL string $FRAMEPLAY_REPORT_URL" "$APP/Contents/Info.plist"
  if [ -n "${FRAMEPLAY_REPORT_TOKEN:-}" ]; then /usr/libexec/PlistBuddy -c "Add :FPReportToken string $FRAMEPLAY_REPORT_TOKEN" "$APP/Contents/Info.plist"; fi
fi

# ícone a partir do ícone do FramePlay (origem a 1024 px: o 512@2x sai sem ampliar; se faltar, recua para o de 512)
ICON_SRC=../images/icon_1024x1024.png
[ -f "$ICON_SRC" ] || ICON_SRC=../images/icon_512x512.png
ICONSET="$WORK/AppIcon.iconset"
mkdir -p "$ICONSET"
for s in 16 32 128 256 512; do
  sips -z $s $s "$ICON_SRC" --out "$ICONSET/icon_${s}x${s}.png" >/dev/null
  d=$((s*2)); sips -z $d $d "$ICON_SRC" --out "$ICONSET/icon_${s}x${s}@2x.png" >/dev/null
done
iconutil -c icns "$ICONSET" -o "$APP/Contents/Resources/AppIcon.icns"

# 4) assinatura local (sem conta de desenvolvedor da Apple)
codesign --force --deep --sign - "$APP"
codesign --verify --deep --strict "$APP" && echo "assinatura ok"

# 5) zip para download
mkdir -p ../out
rm -f ../out/FramePlay-Mac.zip
ditto -c -k --sequesterRsrc --keepParent "$APP" ../out/FramePlay-Mac.zip
ls -la ../out
