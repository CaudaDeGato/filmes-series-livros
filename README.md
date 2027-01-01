# Ver e ler

App Android para registrar o que você assistiu e leu: filmes e séries em uma parte, livros em outra.

Android 8 ou mais novo. [Baixar o APK](https://github.com/CaudaDeGato/filmes-series-livros/releases/latest)

## Princípios

- Funciona offline. A internet serve só para buscar capas e dados dos títulos.
- Os registros ficam no aparelho, com backup em arquivo.

## Como é feito

Kotlin, Jetpack Compose com Material 3 Expressive e Room (SQLite). O código fica em `app/src/main/java/app/vereler`:

| Pasta | O que tem |
| --- | --- |
| `dados` | Tabelas, repositórios, capas, ajustes e backup |
| `dominio` | Regras: progresso, status, ícone calculado, sagas e estatísticas |
| `rede` | TMDB, Google Books, Open Library e Wikidata |
| `trabalho` | Rotina diária que atualiza datas e avisa de episódios novos |
| `ui` | Telas e tema |

A busca de filmes e séries usa uma chave gratuita do TMDB, colada nos ajustes do app. Ela não entra no backup nem no repositório.

```
./gradlew :app:testDebugUnitTest   # testes
./gradlew :app:assembleDebug       # APK de desenvolvimento
```

Com `-Proborazzi.test.record=true`, os testes das telas gravam imagens em `app/build/telas`. Cada envio ao GitHub gera o APK assinado e o confere em um emulador. O que entra na `main` é publicado como versão nova.

Este produto usa a API do TMDB, mas não é endossado nem certificado pelo TMDB.

## Assinatura do app

O certificado público fica em `assinatura/certificado.pem`. A chave privada nunca entra no repositório; ela vem de dois segredos do GitHub Actions:

| Segredo | Conteúdo |
| --- | --- |
| `KEYSTORE_B64` | Keystore PKCS12 em base64, só com a chave privada, sem o certificado |
| `KEYSTORE_SENHA` | Senha do keystore |

O Android exige chave e certificado juntos para assinar, então `assinatura/montar-keystore.sh` une os dois em um arquivo temporário durante o build.
