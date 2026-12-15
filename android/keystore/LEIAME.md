# Assinatura do app Android

A chave privada que assina o FramePlay **não está neste repositório** (a anterior, `gabiflix.jks` + `password.txt`, foi publicada por engano e está no histórico do
Git: tratar como **comprometida**). A chave atual vive só nos segredos do GitHub Actions e numa cópia do dono.

Ficheiros públicos desta pasta:
- `framePlay-novo-cert.pem`: certificado (público) da chave nova. A impressão SHA-256 dele está fixada em `tools/assinatura/impressoes.env`; o CI recusa publicar um APK com outro certificado.
- `lineage.bin`: linhagem de rotação de chave (APK Signature Scheme v3): "certificado antigo -> certificado novo", assinada pela chave antiga. Só tem certificados e assinaturas, não é segredo.

Segredos do repositório (Settings > Secrets and variables > Actions):
- `GABIFLIX_KEYSTORE_BASE64`: o keystore `.p12` em base64 (`base64 -w0 framePlay-novo.p12`)
- `GABIFLIX_KEYSTORE_PASSWORD`: a senha (do keystore e da chave, a mesma; alias `gabiflix`)

Como o APK é assinado: `android.yml` gera o APK sem assinatura (`FRAMEPLAY_SIGN_EXTERNAL=1`) e `tools/assinatura/assinar-release.sh` assina com a chave nova + `--lineage lineage.bin`, depois confere o certificado.
O APK sai assinado **só com v3** (o apksig só aceita v1/v2 com linhagem se a chave antiga também assinar, e ela nunca mais deve assinar). Os aparelhos com Android 9 (API 28) ou mais novo
que têm o app assinado com a chave antiga atualizam por cima, sem desinstalar e sem perder dados. Android 7-8 (API 24-27) deixam de conseguir instalar versões novas.
A chave antiga fica na linhagem sem a capacidade de "reversão": um APK assinado só com ela (a chave é pública) não é aceite por cima de um app que já passou para a chave nova.

Refazer a linhagem (só se mudar de chave outra vez): `tools/assinatura/gerar-linhagem.sh <chave-atual.jks> <senha> <novo.p12 ou cert.pem> <senha|-> android/keystore/lineage.bin`.
