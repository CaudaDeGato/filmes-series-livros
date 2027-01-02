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
| `rede` | Wikidata, Wikipédia, TVmaze e TheTVDB (filmes e séries); Google Books, Open Library e Wikidata (livros) |
| `trabalho` | Rotina diária que atualiza datas e avisa de episódios novos |
| `ui` | Telas e tema |

As buscas não pedem cadastro. Só o TheTVDB, que é opcional, usa uma chave gratuita, digitada nos ajustes e guardada no aparelho.

O livro em que um filme ou uma série se baseia vem do Wikidata.

Os nomes e resumos de episódios em português vêm, nesta ordem, do TheTVDB, da Wikipédia e do Wikidata. O que faltar aparece em inglês, e o app pode traduzir no próprio aparelho com o ML Kit, do Google.

```
./gradlew :app:testDebugUnitTest   # testes
./gradlew :app:assembleDebug       # APK de desenvolvimento
```

Com `-Proborazzi.test.record=true`, os testes das telas gravam imagens em `app/build/telas`. Cada envio ao GitHub gera o APK assinado e o confere em um emulador. O que entra na `main` é publicado como versão nova.

Os textos da Wikipédia e os dados do [TVmaze](https://www.tvmaze.com) têm licença CC BY-SA. As fontes Roboto e Google Sans Flex têm licença SIL Open Font License 1.1 (`app/src/main/assets/licencas`). Parte dos dados de episódios é fornecida pelo [TheTVDB](https://thetvdb.com).

## Assinatura do app

O certificado público fica em `assinatura/certificado.pem`. A chave privada nunca entra no repositório; ela vem de dois segredos do GitHub Actions:

| Segredo | Conteúdo |
| --- | --- |
| `KEYSTORE_B64` | Keystore PKCS12 em base64, só com a chave privada, sem o certificado |
| `KEYSTORE_SENHA` | Senha do keystore |

O Android exige chave e certificado juntos para assinar, então `assinatura/montar-keystore.sh` une os dois em um arquivo temporário durante o build.
