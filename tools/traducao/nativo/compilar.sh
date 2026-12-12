#!/bin/bash
# Compila o Bergamot (tradutor do Firefox: Marian + ruy em ARM) como biblioteca partilhada libgfbergamot.so com a ponte JNI.
# Uso: compilar.sh android-arm64 | linux-arm64   (saída: tools/traducao/nativo/saida/<alvo>/libgfbergamot.so + nonbreaking_prefix.en)
# android-arm64 precisa de ANDROID_NDK_HOME (NDK r26+); linux-arm64 corre num ARM Linux (o teste do CI) e usa a mesma ponte JNI.
set -euo pipefail
ALVO="${1:?alvo: android-arm64 | linux-arm64}"
AQUI="$(cd "$(dirname "$0")" && pwd)"
TRAB="${TRADUCAO_TRAB:-$PWD/bt-$ALVO}"
SAIDA="$AQUI/saida/$ALVO"
# versões fixas: mudar uma é uma decisão (invalida a cache do CI e muda o modelo de memória)
BERGAMOT_SHA=5ae1b1ebb3fa9a3eabed8a64ca6798154bd486eb
MARIAN_SHA=2781d735d4a10dca876d61be587afdab2726293c   # master do Marian com o caminho ruy (ARM); o do bergamot (2022-04) não tem ARM
mkdir -p "$SAIDA"
if [ ! -d "$TRAB/.git" ]; then
  git clone -q https://github.com/mozilla/bergamot-translator "$TRAB"
fi
cd "$TRAB"
git checkout -q "$BERGAMOT_SHA"
git submodule update --init --depth 1 3rd_party/marian-dev 3rd_party/ssplit-cpp
( cd 3rd_party/marian-dev
  git fetch -q --depth 1 origin "$MARIAN_SHA"
  git checkout -q FETCH_HEAD
  git submodule update --init --depth 1 src/3rd_party/sentencepiece src/3rd_party/intgemm src/3rd_party/simd_utils
  git submodule update --init --recursive src/3rd_party/ruy )
# Android com minSdk 24: o glob() do Bionic só existe a partir da API 28 e o pathie-cpp do Marian usa-o (só em Path::glob, que o tradutor nunca chama): tira-se
if [ "$ALVO" = android-arm64 ]; then
  P=3rd_party/marian-dev/src/3rd_party/pathie-cpp/src/path.cpp
  sed -i -e 's|int result = ::glob(nstr.c_str(), flags, NULL, &globinfo);|int result = GLOB_NOMATCH; (void)flags; (void)nstr;|' -e 's|^\(\s*\)globfree(&globinfo);|\1(void)globinfo;|' "$P"
  grep -n "GLOB_NOMATCH; (void)flags" "$P" | head -2
  # Bionic também não tem iconv/nl_langinfo: o pathie só os usa para converter nomes de ficheiro (tudo UTF-8 no Android), por isso trocam-se por stubs
  Q=3rd_party/marian-dev/src/3rd_party/pathie-cpp/src/pathie.cpp
  sed -i -e 's|^#include <iconv.h>|typedef void* iconv_t;\nstatic inline iconv_t iconv_open(const char*, const char*) { return (iconv_t)-1; }\nstatic inline size_t iconv(iconv_t, char**, size_t*, char**, size_t*) { return (size_t)-1; }\nstatic inline int iconv_close(iconv_t) { return 0; }|' \
         -e 's|^#include <langinfo.h>|#define CODESET 0\nstatic inline char* nl_langinfo(int) { static char u[] = \"UTF-8\"; return u; }|' "$Q"
  grep -n "iconv_open\|nl_langinfo" "$Q" | head -4
fi
# a ponte JNI entra como mais um alvo do bergamot (liga tudo estaticamente: uma só .so)
cp "$AQUI/gf_bergamot_jni.cpp" app/gf_bergamot_jni.cpp
if ! grep -q gfbergamot app/CMakeLists.txt; then
cat >> app/CMakeLists.txt <<'CM'

find_package(JNI QUIET)
if(ANDROID)
  add_library(gfbergamot SHARED gf_bergamot_jni.cpp)
else()
  add_library(gfbergamot SHARED gf_bergamot_jni.cpp)
  target_include_directories(gfbergamot PRIVATE ${JNI_INCLUDE_DIRS})
endif()
target_link_libraries(gfbergamot PRIVATE bergamot-translator)
set_target_properties(gfbergamot PROPERTIES CXX_VISIBILITY_PRESET hidden)
if(ANDROID)
  target_link_libraries(gfbergamot PRIVATE log)
  target_link_options(gfbergamot PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
endif()
CM
fi
mkdir -p build && cd build
COMUM=(-DCMAKE_BUILD_TYPE=Release -DUSE_WASM_COMPATIBLE_SOURCE=on -DUSE_ONNX_SGEMM=off -DUSE_RUY=on -DUSE_RUY_SGEMM=on
  -DCOMPILE_UNIT_TESTS=off -DCOMPILE_TESTS=off -DGIT_SUBMODULE=OFF -DCMAKE_PROJECT_INCLUDE="$AQUI/arm-defs.cmake" -DCMAKE_POLICY_VERSION_MINIMUM=3.5)
export CMAKE_POLICY_VERSION_MINIMUM=3.5   # o cmake 4 recusa projetos antigos (pcre2, cpuinfo): também nos sub-projetos
T0=$(date +%s)
case "$ALVO" in
  android-arm64)
    : "${ANDROID_NDK_HOME:?falta ANDROID_NDK_HOME}"
    cmake .. "${COMUM[@]}" -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
      -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-24 -DANDROID_STL=c++_static -DBUILD_ARCH=armv8-a \
      -DCMAKE_C_FLAGS_RELEASE="-O2 -g0" -DCMAKE_CXX_FLAGS_RELEASE="-O2 -g0" ;;
  linux-arm64)
    cmake .. "${COMUM[@]}" -DBUILD_ARCH=armv8-a ;;
  *) echo "alvo desconhecido: $ALVO"; exit 2 ;;
esac
make -j"$(nproc)" gfbergamot > make.log 2>&1 || { echo "=== ERROS DA COMPILAÇÃO"; grep -n -B2 -A6 -E "error:|Error 1|fatal|undefined reference|CMake Error" make.log | cut -c1-400 | head -150; exit 1; }
tail -3 make.log
echo "compilacao_s=$(( $(date +%s) - T0 ))"
LIB=$(find . -name libgfbergamot.so | head -1)
cp "$LIB" "$SAIDA/libgfbergamot.so"
if [ "$ALVO" = android-arm64 ]; then "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip --strip-unneeded "$SAIDA/libgfbergamot.so"; else strip --strip-unneeded "$SAIDA/libgfbergamot.so"; fi
cp ../3rd_party/ssplit-cpp/nonbreaking_prefixes/nonbreaking_prefix.en "$SAIDA/"
ls -la "$SAIDA"
