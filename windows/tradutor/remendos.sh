#!/bin/bash
# Corre na pasta do bergamot-translator: o que falta para o compilar com clang + libc++ para Windows (o projeto só conta com o MSVC). Cada troca tem de acertar, senão pára.
set -euo pipefail
M=3rd_party/marian-dev/src/3rd_party
troca() { local f=$1; shift; cp "$f" /tmp/antes; perl -0pi -e "$1" "$f"; cmp -s "$f" /tmp/antes && { echo "remendo sem efeito: $f"; exit 1; }; return 0; }
( cd 3rd_party/marian-dev && git checkout -q -f . && git submodule foreach -q --recursive 'git checkout -q -f .' )
git checkout -q -f src
# os «fstream» do pathie: o caminho do MSVC (abrir com wchar_t) também existe na libc++
for f in include/pathie_ofstream.hpp include/pathie_ifstream.hpp src/pathie_ofstream.cpp src/pathie_ifstream.cpp; do troca "$M/pathie-cpp/$f" 's/defined\(__GNUC__\)/defined(NUNCA_LIBSTDCXX)/g; s/defined\(_MSC_VER\)/defined(_WIN32)/g'; done
# (os nomes vão em UTF-8: a ponte põe o CRT nesse modo)
sed -i 's/path\.native(), mode/path.str(), mode/' $M/pathie-cpp/src/pathie_ofstream.cpp $M/pathie-cpp/src/pathie_ifstream.cpp
# no Linux os nomes dos cabeçalhos distinguem maiúsculas
sed -i 's/<Windows\.h>/<windows.h>/; s/<Shlobj\.h>/<shlobj.h>/' $M/pathie-cpp/src/*.cpp $M/pathie-cpp/include/*.hpp
troca $M/spdlog/details/os.h 's/Last error: " \+ GetLastError\(\)/Last error: " + std::to_string(GetLastError())/'
troca $M/sentencepiece/src/trainer_interface.cc 's/constexpr (unicode_script::ScriptType kAnyType)/const $1/'
# memória alinhada: no Windows pede-se e devolve-se pelo par próprio
troca src/translator/aligned.h 's/#ifdef _MSC_VER\n\/\/ Ensure[^\n]*\n#include <vcruntime.h>\n/#ifdef _WIN32\n/; s/#ifdef _MSC_VER/#ifdef _WIN32/g'
[ -f $M/simd_utils/sse2neon.h ] && troca $M/simd_utils/sse2neon.h 's/(FORCE_INLINE void _mm_free\(void \*addr\)\n\{\n    )free\(addr\)/$1_aligned_free(addr)/; s/(FORCE_INLINE void \*_mm_malloc\(size_t size, size_t align\)\n)\{.*?\n\}\n/$1\{\n    return _aligned_malloc(size, align < 8 ? 8 : align);\n}\n/s'
# este cpuinfo não conhece o Windows em ARM (não arranca e o ruy ficava sem dotprod): pergunta-se ao próprio Windows (43 = PF_ARM_V82_DP_INSTRUCTIONS_AVAILABLE)
if [ "${1:-}" = arm64 ]; then
  troca $M/ruy/ruy/cpuinfo.cc 's/return EnsureInitialized\(\) && cpuinfo_has_arm_neon_dot\(\);/return IsProcessorFeaturePresent(43);/; s/\nnamespace ruy \{/\n#include <windows.h>\n\nnamespace ruy \{/'
  # x18 é do sistema no Windows em ARM: o assembly do ruy não lhe pode tocar
  ! grep -rnE '\b[xw]18\b' $M/ruy/ruy --include=*.cc --include=*.h || exit 1
fi
# a ponte JNI é a do Android: memória de pico, sinais (a JVM do Windows não os usa) e caminhos com acentos (o CRT lê os nomes em UTF-8)
troca app/gf_bergamot_jni.cpp 's/#include <sys\/resource\.h>/#include <locale.h>\n#include <windows.h>\n#include <psapi.h>/; s/struct SinaisGuardados \{.*?\n\};/struct SinaisGuardados { ~SinaisGuardados() {} };/s; s/g_used = true;/g_used = true;\n  setlocale(LC_CTYPE, ".UTF-8");/; s/struct rusage ru;.*?ru_maxrss\);/PROCESS_MEMORY_COUNTERS m;\n  return GetProcessMemoryInfo(GetCurrentProcess(), &m, sizeof(m)) ? static_cast<jlong>(m.PeakWorkingSetSize \/ 1024) : -1;/s'
[ "$(grep -cE 'psapi|~SinaisGuardados\(\) \{\}|setlocale|PeakWorkingSetSize' app/gf_bergamot_jni.cpp)" = 4 ] || { echo "a ponte mudou: rever remendos.sh"; exit 1; }
exit 0
