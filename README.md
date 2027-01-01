# Filmes, séries e livros

App Android para registrar o que você assistiu e leu: filmes e séries em uma parte, livros em outra.

Em fase inicial: ainda não há código do app.

## Princípios

- Funciona offline. A internet serve só para buscar capas e dados dos títulos.
- Os registros ficam no aparelho, com backup em arquivo.

## Assinatura do app

O certificado público fica em `assinatura/certificado.pem`. A chave privada nunca entra no repositório; ela vem de dois segredos do GitHub Actions:

| Segredo | Conteúdo |
| --- | --- |
| `KEYSTORE_B64` | Keystore PKCS12 em base64, só com a chave privada, sem o certificado |
| `KEYSTORE_SENHA` | Senha do keystore |

O Android exige chave e certificado juntos para assinar, então `assinatura/montar-keystore.sh` une os dois em um arquivo temporário durante o build. O alias da chave é `app`.
