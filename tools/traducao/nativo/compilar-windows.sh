#!/bin/bash
# O mesmo Bergamot do compilar.sh, para Windows (gfbergamot.dll), compilado no Linux com o llvm-mingw. Uso: compilar-windows.sh x64|arm64 ; LLVM_MINGW = pasta do compilador, JAVA_HOME = um JDK (só o jni.h)
set -euo pipefail
A="${1:?x64 ou arm64}"; AQUI="$(cd "$(dirname "$0")" && pwd)"; TRAB="${TRADUCAO_TRAB:-$PWD/bt-win-$A}"; SAIDA="$AQUI/saida/windows-$A"
eval "$(grep -E '^(BERGAMOT|MARIAN)_SHA=' "$AQUI/compilar.sh" | sed 's/ *#.*//')"
case $A in x64) T=x86_64; P=AMD64; ARCH=x86-64-v2;; arm64) T=aarch64; P=aarch64; ARCH=armv8-a;; esac
mkdir -p "$SAIDA" "$TRAB/inc"
[ -d "$TRAB/src/.git" ] || git clone -q https://github.com/mozilla/bergamot-translator "$TRAB/src"
cd "$TRAB/src"; git checkout -q -f "$BERGAMOT_SHA"; git submodule update --init --depth 1 3rd_party/marian-dev 3rd_party/ssplit-cpp
( cd 3rd_party/marian-dev; git fetch -q --depth 1 origin "$MARIAN_SHA"; git checkout -q -f FETCH_HEAD
  git submodule update --init --depth 1 src/3rd_party/sentencepiece src/3rd_party/intgemm src/3rd_party/simd_utils; git submodule update --init --recursive src/3rd_party/ruy )
cp "$JAVA_HOME/include/jni.h" "$AQUI/win/jni_md.h" "$TRAB/inc/"
cat > "$TRAB/cadeia.cmake" <<C
set(CMAKE_SYSTEM_NAME Windows)
set(CMAKE_SYSTEM_PROCESSOR $P)
foreach(l C CXX)
endforeach()
set(CMAKE_C_COMPILER $LLVM_MINGW/bin/$T-w64-mingw32-clang)
set(CMAKE_CXX_COMPILER $LLVM_MINGW/bin/$T-w64-mingw32-clang++)
set(CMAKE_RC_COMPILER $LLVM_MINGW/bin/$T-w64-mingw32-windres)
set(CMAKE_FIND_ROOT_PATH $LLVM_MINGW/$T-w64-mingw32)
set(CMAKE_FIND_ROOT_PATH_MODE_PROGRAM NEVER)
set(CMAKE_FIND_ROOT_PATH_MODE_LIBRARY ONLY)
set(CMAKE_FIND_ROOT_PATH_MODE_INCLUDE ONLY)
C
PV=10.39; PD="$TRAB/pcre2"
if [ ! -f "$PD/lib/libpcre2-8.a" ]; then
  mkdir -p "$TRAB/pcre2-src"; curl -fsSL "https://github.com/PhilipHazel/pcre2/releases/download/pcre2-$PV/pcre2-$PV.tar.gz" | tar xz -C "$TRAB/pcre2-src" --strip-components=1
  cmake -S "$TRAB/pcre2-src" -B "$TRAB/pcre2-bld" -DCMAKE_TOOLCHAIN_FILE="$TRAB/cadeia.cmake" -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF -DPCRE2_BUILD_PCRE2GREP=OFF -DPCRE2_BUILD_TESTS=OFF \
    -DPCRE2_SUPPORT_JIT=ON -DCMAKE_INSTALL_PREFIX="$PD" -DCMAKE_POLICY_VERSION_MINIMUM=3.5 > "$TRAB/pcre2.log" 2>&1 && cmake --build "$TRAB/pcre2-bld" -j"$(nproc)" >> "$TRAB/pcre2.log" 2>&1 && cmake --install "$TRAB/pcre2-bld" >> "$TRAB/pcre2.log" 2>&1 || { tail -30 "$TRAB/pcre2.log"; exit 1; }
fi
cp "$AQUI/gf_bergamot_jni.cpp" app/
git checkout -q app/CMakeLists.txt
cat >> app/CMakeLists.txt <<CM
add_library(gfbergamot SHARED gf_bergamot_jni.cpp)
target_include_directories(gfbergamot PRIVATE "$TRAB/inc")
target_link_libraries(gfbergamot PRIVATE bergamot-translator psapi)
target_link_options(gfbergamot PRIVATE -static -Wl,--gc-sections -Wl,-s)
set_target_properties(gfbergamot PROPERTIES PREFIX "")
CM
[ -x "$AQUI/win/remendos.sh" ] && "$AQUI/win/remendos.sh" "$A"
export CMAKE_POLICY_VERSION_MINIMUM=3.5
X=(-DUSE_RUY_SGEMM=on -DUSE_ONNX_SGEMM=off); [ $A = arm64 ] && X+=(-DUSE_RUY=on)
cmake -S . -B build -G Ninja -DCMAKE_TOOLCHAIN_FILE="$TRAB/cadeia.cmake" -DCMAKE_BUILD_TYPE=Release -DUSE_WASM_COMPATIBLE_SOURCE=on "${X[@]}" -DBUILD_ARCH=$ARCH -DCOMPILE_UNIT_TESTS=off -DCOMPILE_TESTS=off -DGIT_SUBMODULE=OFF \
  -DCMAKE_PROJECT_INCLUDE="$AQUI/arm-defs.cmake" -DCMAKE_POLICY_VERSION_MINIMUM=3.5 -DSSPLIT_USE_INTERNAL_PCRE2=OFF -DPCRE2_LIBRARIES="$PD/lib/libpcre2-8.a" -DPCRE2_INCLUDE_DIRS="$PD/include" \
  -DCMAKE_C_FLAGS_RELEASE="-O2 -g0 -DPCRE2_STATIC" -DCMAKE_CXX_FLAGS_RELEASE="-O2 -g0 -DPCRE2_STATIC" > cmake.log 2>&1 || { echo "=== CMAKE"; tail -60 cmake.log; exit 1; }
ninja -C build -k 0 gfbergamot > ninja.log 2>&1 || { echo "=== ERROS"; grep -E "error:|undefined symbol|lld: error" ninja.log | sed "s|$TRAB/src/||g" | sort | uniq -c | sort -rn | cut -c1-260 | head -90; exit 1; }
cp "$(find build -name gfbergamot.dll | head -1)" "$SAIDA/"; ls -la "$SAIDA"
