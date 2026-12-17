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
