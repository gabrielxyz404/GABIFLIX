# Contas do FramePlay: o que o ecrã de entrada tem de fazer

Servidor: `worker.js` (os pedidos estão no cabeçalho). Endereço: `NuvemLegendas.BASE` (Android) / `NuvemLegendas.base` (Mac).

1. **Palavra-passe:** nunca sai do aparelho. Derivar `mestra = PBKDF2-HMAC-SHA256(palavra-passe, "frameplay:" + nome em minúsculas, 200 000 voltas, 32 bytes)`;
   `chave = HMAC-SHA256(mestra, "entrar")` em hex (64) é a que se envia; `cifra = HMAC-SHA256(mestra, "cifrar")` fica no aparelho.
   Igual no telemóvel, TV e Mac, senão a mesma palavra-passe não entra nos três.
2. **Criar / entrar:** `POST /conta` ou `POST /entrar`. A 1.ª conta é a do dono; as outras precisam de convite (`POST /convite`).
3. **Guardar o `token`** (é o que liga as legendas traduzidas):
   - Android (telemóvel e TV): SharedPreferences `fp_conta`, chave `token`
   - Mac: UserDefaults `fpContaToken`
   - Ao sair: `POST /sair` e apagar o token.
4. **Addons, lista, «Continuar a ver»:** `GET/PUT /dados/<nome>`, sempre cifrados com `cifra` (AES-256-GCM): os endereços dos addons têm chaves. Em 409, juntar com o que veio e gravar de novo.

Nunca pôr token, chaves ou palavra-passe em registos. As legendas (`/legenda/...`) são tratadas no leitor; o ecrã de entrada não mexe nelas.
