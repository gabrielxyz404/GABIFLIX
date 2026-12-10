# Incluído por CMAKE_PROJECT_INCLUDE depois de cada project(): as definições ARM do Marian só valiam dentro da pasta dele e o set(CMAKE_CXX_FLAGS ...) do Marian
# apaga as flags passadas na linha de comandos (e o 3rd_party/CMakeLists.txt do bergamot copia-o para o projeto-pai). add_compile_definitions não é apagado.
if(CMAKE_SYSTEM_PROCESSOR MATCHES "aarch64|arm")
  add_compile_definitions(ARM FMA SSE USE_RUY_SGEMM=1 COMPILE_CPU=1)
  add_compile_options(-flax-vector-conversions)
endif()
