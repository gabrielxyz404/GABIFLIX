# Relatórios de erro: destino privado

## Estado
- Toda a saída de relatório (Android: `CrashReporter.send`; Mac: `AnalysisReport.post`) passa pela limpeza `ReportSanitizer` (Java e Swift, mesmos padrões, mesmos casos de teste em `sanitizar-casos.tsv`).
- O destino continua a ser o tópico público antigo do ntfy **até** o dono configurar um destino privado. Quem lê o tópico vê relatórios já limpos, mas ainda vê que há relatórios.

## Opção mínima recomendada: Cloudflare Worker (grátis, ~10 minutos)
O app passa a falar com o Worker; o Worker reencaminha para um tópico ntfy cujo nome **só ele** conhece. O nome do tópico deixa de estar no repositório e no APK.
1. Cloudflare > Workers & Pages > Create Worker, colar `tools/relatorios/worker.js`, Deploy.
2. No Worker, Settings > Variables (tipo *Secret*): `NTFY_TOPIC` = nome novo, longo e aleatório (ex. 32 letras/números); e `WRITE_TOKEN` = outro valor aleatório.
3. No GitHub (Settings > Secrets and variables > Actions): variável `GABIFLIX_REPORT_URL` = endereço do Worker (`https://....workers.dev`) e segredo `GABIFLIX_REPORT_TOKEN` = o mesmo valor de `WRITE_TOKEN`.
4. Subscrever o tópico novo no app ntfy do dono. O próximo build já envia para lá (Android: `android.yml`; Mac: `mac.yml`). Sem a variável, tudo continua no tópico antigo.
Limites: quem extrai o token do APK pode enviar lixo (não consegue ler nada). Apps já instalados continuam a enviar para o tópico antigo até atualizarem: não apagar nem trocar esse tópico antes.

## Alternativa: ntfy.sh com conta
Tópico reservado + token só de escrita (`GABIFLIX_REPORT_URL=https://ntfy.sh/<topico>`, `GABIFLIX_REPORT_TOKEN=tk_...`). Tópicos reservados exigem plano pago do ntfy.sh.
