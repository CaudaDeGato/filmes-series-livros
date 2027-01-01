# Regras do repositório

Este repositório é público. Nada pessoal, sensível ou secreto pode entrar em arquivos, commits, branches, issues ou pull requests:

- Nenhum nome de pessoa, e-mail pessoal, link de documento privado, de projeto ou de sessão.
- Nos commits, usar autor e e-mail `noreply`. Não incluir a linha `Claude-Session`.
- Nos pull requests, não incluir a linha "Requested by" nem links de projeto ou de sessão.
- Keystore, chave privada, senhas e chaves de API ficam só em segredos do GitHub Actions e nunca aparecem em logs.
- Segredos de assinatura: `KEYSTORE_B64` (keystore sem o certificado público) e `KEYSTORE_SENHA`.
