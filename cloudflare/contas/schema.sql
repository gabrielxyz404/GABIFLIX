-- FramePlay contas (Cloudflare D1 / SQLite). Aplicar: wrangler d1 execute <base> --file=schema.sql --remote
CREATE TABLE IF NOT EXISTS users (
  id         TEXT PRIMARY KEY,            -- 24 hex (como o _id do serviço de origem)
  email      TEXT NOT NULL UNIQUE,        -- minúsculas
  pass       TEXT NOT NULL,               -- pbkdf2$<iterações>$<sal b64>$<hash b64>
  created    TEXT NOT NULL                -- ISO
);

-- só o hash SHA-256 da authKey; a chave em claro só existe no aparelho
CREATE TABLE IF NOT EXISTS sessions (
  hash       TEXT PRIMARY KEY,
  user_id    TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  created    TEXT NOT NULL,
  last_used  TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS sessions_user ON sessions(user_id);

-- coleção de addons: o JSON tal e qual (inclui transportUrl com chaves RD/TorBox: dado privado, nunca em logs)
CREATE TABLE IF NOT EXISTS addons (
  user_id    TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  json       TEXT NOT NULL,
  modified   TEXT NOT NULL
);

-- biblioteca (Mais tarde, Continuar a ver, vistos): um registo por título, objeto guardado quase tal e qual em data
CREATE TABLE IF NOT EXISTS library (
  user_id    TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  id         TEXT NOT NULL,               -- _id (ex. tt0944947)
  type       TEXT,
  name       TEXT,
  poster     TEXT,
  mtime      TEXT NOT NULL,               -- _mtime ISO (ordem lexicográfica = cronológica)
  removed    INTEGER NOT NULL DEFAULT 0,
  data       TEXT NOT NULL,               -- objeto completo (state.timeOffset/duration/video_id/watched/timesWatched/flaggedWatched...)
  PRIMARY KEY (user_id, id)
);

CREATE TABLE IF NOT EXISTS login_attempts (
  n          INTEGER PRIMARY KEY AUTOINCREMENT,
  k          TEXT NOT NULL,               -- "e:<email>" ou "i:<ip>"
  ts         INTEGER NOT NULL             -- ms
);
CREATE INDEX IF NOT EXISTS login_attempts_k ON login_attempts(k, ts);

-- PERFIS (aditivo: nada do que existe muda). Até 5 por conta; os addons continuam partilhados pela conta.
CREATE TABLE IF NOT EXISTS profiles (
  user_id    TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  id         TEXT NOT NULL,               -- 12 hex
  name       TEXT NOT NULL,
  avatar     TEXT NOT NULL,               -- a1..a12 (desenhos da app)
  app_lang   TEXT NOT NULL DEFAULT 'auto',-- auto|pt|en|es|fr|de
  audio_lang TEXT NOT NULL DEFAULT '',    -- ''|pt|en|de|es|fr|it
  sub_lang   TEXT NOT NULL DEFAULT 'pt',  -- ''|pt|en|de|es|fr|it
  pos        INTEGER NOT NULL DEFAULT 0,  -- ordem de criação
  created    TEXT NOT NULL,
  PRIMARY KEY (user_id, id)
);

-- biblioteca por perfil (Mais tarde, Continuar a ver, vistos). A tabela library antiga fica intacta (sem perfil; já ninguém a lê).
CREATE TABLE IF NOT EXISTS plibrary (
  user_id    TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  profile_id TEXT NOT NULL,
  id         TEXT NOT NULL,
  type       TEXT,
  name       TEXT,
  poster     TEXT,
  mtime      TEXT NOT NULL,
  removed    INTEGER NOT NULL DEFAULT 0,
  data       TEXT NOT NULL,
  PRIMARY KEY (user_id, profile_id, id)
);

-- EM USO (aditivo): o que está a tocar agora, para avisar os outros aparelhos da conta. Uma linha por reprodução; sem batida em 3 min deixa de contar.
CREATE TABLE IF NOT EXISTS playing (
  user_id      TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  play_id      TEXT NOT NULL,              -- 24 hex
  provider     TEXT NOT NULL,              -- rd|tb
  profile_id   TEXT NOT NULL DEFAULT '',
  profile_name TEXT NOT NULL DEFAULT '',
  device       TEXT NOT NULL,              -- tv|phone|mac|web
  device_id    TEXT NOT NULL,              -- aleatório, por aparelho (para não se avisar a si mesmo)
  title        TEXT NOT NULL DEFAULT '',
  beat         INTEGER NOT NULL,           -- ms da última batida
  PRIMARY KEY (user_id, play_id)
);

-- DONO (aditivo): quem pode criar convites. Preenche-se à mão (ver README); a app e o Worker nunca escrevem aqui.
CREATE TABLE IF NOT EXISTS admins (
  user_id    TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE
);

-- CONVITES (aditivo): cada código é a chave de uma conta sem e-mail nem palavra-passe. Só o hash SHA-256 do código.
CREATE TABLE IF NOT EXISTS invites (
  id         TEXT PRIMARY KEY,            -- 12 hex
  hash       TEXT NOT NULL UNIQUE,        -- SHA-256 do código em uso (12 caracteres, sem hífenes)
  hint       TEXT NOT NULL,               -- primeiros 2 caracteres, para o reconhecer na lista
  note       TEXT NOT NULL DEFAULT '',    -- nome da conta (até 40 caracteres)
  created_by TEXT NOT NULL,               -- id do dono (sem cascata: apagar o dono não apaga as contas já criadas)
  created    INTEGER NOT NULL,            -- ms
  expires    INTEGER NOT NULL,            -- ms: prazo do PRIMEIRO uso (30 dias)
  user_id    TEXT REFERENCES users(id) ON DELETE CASCADE,   -- a conta; NULL = por usar
  used       INTEGER,                     -- ms do primeiro uso
  cancelled  INTEGER,                     -- ms (só antes do primeiro uso)
  blocked    INTEGER,                     -- ms; NULL = o código entra
  ver        INTEGER NOT NULL DEFAULT 1   -- sobe em cada «Novo código»
);
CREATE UNIQUE INDEX IF NOT EXISTS invites_user ON invites(user_id);

-- LEGENDAS TRADUZIDAS (aditivo): uma por título e língua, só da própria conta. file = o ficheiro de vídeo para que foi feita (hash ou nome)
CREATE TABLE IF NOT EXISTS subtitles (
  user_id    TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  title      TEXT NOT NULL,               -- tt0111161 ou tt0903747:1:2
  lang       TEXT NOT NULL,
  file       TEXT NOT NULL DEFAULT '',
  srt        TEXT NOT NULL,
  updated    INTEGER NOT NULL,            -- ms
  PRIMARY KEY (user_id, title, lang)
);
