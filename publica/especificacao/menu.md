# Menu (`FP.menuV(contentor, fechar)`)

Preenche o contentor do menu. No telemóvel sobe de baixo (arrastar o puxador para baixo fecha); no Mac e navegador abre junto ao botão.

## Entradas

`FP.api` (`local()`, `label()`), `FP.profiles` (actual, lista, `select`), `FP.store` (contagens), `FP.pubTrailers` / `FP.trailers`, `FP.app`, `FP.phone()`.

## Regras

- Cabeçalho: perfil em uso (avatar `FP.avatar`, nome) e a conta, ou «Neste aparelho». Tocar no avatar mostra os outros perfis (`data-fp="menu-profile"`, `menu-others`, `menu-o-<id>`); escolher troca e redesenha (`FP.router.refresh()`). Com um só perfil, sem essa acção.
- Duas contagens: quantos «a continuar» e quantos em «Mais tarde».
- Entradas, por `data-fp`: `menu-library` (só Mac e tablet), `menu-trailers` (só telemóvel, e só se houver trailers), `menu-settings`, `menu-addons`. No Mac mostram o atalho (⌘2, ⌘vírgula, ⌘4).
- Última entrada (`data-fp="logout"`): sem conta, «Sincronizar com uma conta» (vai a `#/login`); com conta, «Terminar sessão» (`FP.api.logout()`, limpa `store.lib` e `store.addons`, vai a `#/login`).
- Escolher uma entrada fecha o menu primeiro. Entradas com `role="menuitem"`.

## Provas

`menu_test.py`; `provar_web.py`.
