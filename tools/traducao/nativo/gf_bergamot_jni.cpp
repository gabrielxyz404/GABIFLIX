// Ponte JNI mínima para o Bergamot (motor do tradutor do Firefox, Marian): carregar um modelo e traduzir um lote de falas.
// Texto sempre em byte[] UTF-8 (o NewStringUTF do JNI só aceita "UTF-8 modificado": emojis e afins rebentariam).
// Uma fala = um texto de entrada = um texto de saída, pela mesma ordem (o SRT volta com os mesmos tempos).
#include <signal.h>
#include <jni.h>
#ifdef _WIN32
#include <windows.h>
#include <psapi.h>
#else
#include <sys/resource.h>
#endif

#include <memory>
#include <string>
#include <vector>

#include "translator/parser.h"
#include "translator/response.h"
#include "translator/response_options.h"
#include "translator/service.h"
#include "translator/translation_model.h"

using namespace marian::bergamot;

namespace {
// o Marian regista registadores globais ao ler a configuração e aborta o processo se um segundo modelo for criado no mesmo processo:
// por isso é UM modelo por processo (o TradutorService morre no fim de cada tradução) e um segundo pedido falha com uma exceção em vez de abortar
bool g_used = false;
struct Handle {
  std::unique_ptr<BlockingService> svc;
  std::shared_ptr<TranslationModel> model;
};

void throwJava(JNIEnv* env, const std::string& msg) {
  jclass c = env->FindClass("java/lang/IllegalStateException");
  if (c) env->ThrowNew(c, msg.c_str());
}

std::string toStd(JNIEnv* env, jbyteArray a) {
  jsize n = env->GetArrayLength(a);
  std::string s(static_cast<size_t>(n), '\0');
  if (n > 0) env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(&s[0]));
  return s;
}

// O Marian instala, ao criar os registos, os seus próprios tratadores de SIGSEGV/SIGFPE (escrevem ABORT e abortam). A JVM/ART usa o SIGSEGV
// para as suas verificações (null checks, pilha, safepoints): com o tratador do Marian por cima, um SIGSEGV "normal" do runtime mata o processo.
// Guarda-se o tratador que lá estava e repõe-se no fim.
#ifdef _WIN32
struct SinaisGuardados {   // no Windows não há sigaction; a JVM trata as suas exceções por outro caminho (SEH), mas os do CRT repõem-se na mesma
  void (*segv)(int), (*fpe)(int);
  SinaisGuardados() { segv = signal(SIGSEGV, SIG_DFL); fpe = signal(SIGFPE, SIG_DFL); }
  ~SinaisGuardados() { signal(SIGSEGV, segv); signal(SIGFPE, fpe); }
};
#else
struct SinaisGuardados {
  struct sigaction segv, fpe, bus;
  SinaisGuardados() { sigaction(SIGSEGV, nullptr, &segv); sigaction(SIGFPE, nullptr, &fpe); sigaction(SIGBUS, nullptr, &bus); }
  ~SinaisGuardados() { sigaction(SIGSEGV, &segv, nullptr); sigaction(SIGFPE, &fpe, nullptr); sigaction(SIGBUS, &bus, nullptr); }
};
#endif
}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_io_github_gabrielxyz404_gabiflix_NativeBergamot_nCreate(JNIEnv* env, jclass, jstring cfg) {
  if (g_used) { throwJava(env, "bergamot: só um modelo por processo"); return 0; }
  g_used = true;
  SinaisGuardados sinais;
  try {
    const char* p = env->GetStringUTFChars(cfg, nullptr);
    std::string path(p ? p : "");
    if (p) env->ReleaseStringUTFChars(cfg, p);
    std::unique_ptr<Handle> h(new Handle());
    BlockingService::Config sc;
    sc.cacheSize = 0;
    sc.logger.level = "off";
    h->svc.reset(new BlockingService(sc));
    auto options = parseOptionsFromFilePath(path);
    h->model = std::make_shared<TranslationModel>(options);
    return reinterpret_cast<jlong>(h.release());
  } catch (const std::exception& e) {
    throwJava(env, std::string("bergamot: ") + e.what());
  } catch (...) {
    throwJava(env, "bergamot: erro desconhecido ao carregar o modelo");
  }
  return 0;
}

JNIEXPORT jobjectArray JNICALL Java_io_github_gabrielxyz404_gabiflix_NativeBergamot_nTranslate(JNIEnv* env, jclass, jlong hp, jobjectArray src) {
  Handle* h = reinterpret_cast<Handle*>(hp);
  if (!h) { throwJava(env, "bergamot: modelo não carregado"); return nullptr; }
  try {
    jsize n = env->GetArrayLength(src);
    std::vector<std::string> in;
    in.reserve(static_cast<size_t>(n));
    for (jsize i = 0; i < n; i++) {
      jbyteArray a = static_cast<jbyteArray>(env->GetObjectArrayElement(src, i));
      in.push_back(a ? toStd(env, a) : std::string());
      if (a) env->DeleteLocalRef(a);
    }
    std::vector<ResponseOptions> ro(static_cast<size_t>(n));
    std::vector<Response> out = h->svc->translateMultiple(h->model, std::move(in), ro);
    jclass bc = env->FindClass("[B");
    jobjectArray res = env->NewObjectArray(n, bc, nullptr);
    for (jsize i = 0; i < n && static_cast<size_t>(i) < out.size(); i++) {
      const std::string& t = out[static_cast<size_t>(i)].target.text;
      jbyteArray b = env->NewByteArray(static_cast<jsize>(t.size()));
      if (!t.empty()) env->SetByteArrayRegion(b, 0, static_cast<jsize>(t.size()), reinterpret_cast<const jbyte*>(t.data()));
      env->SetObjectArrayElement(res, i, b);
      env->DeleteLocalRef(b);
    }
    return res;
  } catch (const std::exception& e) {
    throwJava(env, std::string("bergamot: ") + e.what());
  } catch (...) {
    throwJava(env, "bergamot: erro desconhecido a traduzir");
  }
  return nullptr;
}

JNIEXPORT void JNICALL Java_io_github_gabrielxyz404_gabiflix_NativeBergamot_nDestroy(JNIEnv*, jclass, jlong hp) {
  delete reinterpret_cast<Handle*>(hp);
}

// pico de memória residente do processo (KB; no Linux e no Android o ru_maxrss vem em KB)
JNIEXPORT jlong JNICALL Java_io_github_gabrielxyz404_gabiflix_NativeBergamot_nPeakRssKb(JNIEnv*, jclass) {
#ifdef _WIN32
  PROCESS_MEMORY_COUNTERS m;
  return GetProcessMemoryInfo(GetCurrentProcess(), &m, sizeof(m)) ? static_cast<jlong>(m.PeakWorkingSetSize / 1024) : -1;
#else
  struct rusage ru;
  if (getrusage(RUSAGE_SELF, &ru) != 0) return -1;
  return static_cast<jlong>(ru.ru_maxrss);
#endif
}

}  // extern "C"
