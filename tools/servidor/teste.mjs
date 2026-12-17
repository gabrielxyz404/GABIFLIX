// node tools/servidor/teste.mjs
import { readFileSync } from "node:fs";
const w = (await import("data:text/javascript;base64," + readFileSync(new URL("./worker.js", import.meta.url)).toString("base64"))).default;
const m = new Map(), env = { DADOS: { get: async (k) => (m.has(k) ? m.get(k) : null), put: async (k, v) => void m.set(k, v) } };
const C = "ABCDEFGH23", go = (method, p, { code, body } = {}) => w.fetch(new Request("https://x" + p, { method, body, headers: code ? { authorization: "Bearer " + code } : {} }), env);
let bad = 0;
const is = async (name, p, status, text) => { const r = await p, t = await r.text(); const ok = r.status === status && (text === undefined || t === text); if (!ok) bad++; console.log(ok ? "ok   " : "FALHA", name, r.status); };
const srt = "1\n00:00:01,000 --> 00:00:02,000\nOlá, você está bem?\n";
await is("antes do código, nada entra", go("PUT", "/legenda/tt1", { code: C, body: srt }), 401);
await is("código fraco recusado", go("POST", "/codigo", { body: '{"codigo":"123"}' }), 400);
await is("cria o código", go("POST", "/codigo", { body: JSON.stringify({ codigo: C }) }), 201);
await is("não se cria outro por cima", go("POST", "/codigo", { body: '{"codigo":"ZZZZZZZZZZ"}' }), 409);
await is("código certo", go("GET", "/codigo", { code: C }), 204);
await is("código errado", go("GET", "/legenda/tt1", { code: "ZZZZZZZZZZ" }), 401);
await is("sem código", go("GET", "/legenda/tt1"), 401);
await is("ainda não há", go("GET", "/legenda/tt1:1:2", { code: C }), 404);
await is("guarda", go("PUT", "/legenda/tt1:1:2", { code: C, body: srt }), 204);
await is("devolve igual", go("GET", "/legenda/tt1:1:2", { code: C }), 200, srt);
await is("devolve igual (: codificado)", go("GET", "/legenda/tt1%3A1%3A2", { code: C }), 200, srt);
await is("título estranho", go("GET", "/legenda/..%2Fcodigo", { code: C }), 400);
await is("não é legenda", go("PUT", "/legenda/tt1", { code: C, body: "<html>" }), 400);
await is("grande demais", go("PUT", "/legenda/tt1", { code: C, body: srt + "x".repeat(400001) }), 413);
if ([...m.values()].includes(C)) { bad++; console.log("FALHA o código ficou guardado em claro"); }
console.log("falhas:", bad); process.exit(bad ? 1 : 0);
