package app.vereler.rede

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** Falha com mensagem pronta para mostrar na tela. */
class ErroRede(mensagem: String, causa: Throwable? = null, val codigo: Int? = null) : IOException(mensagem, causa)

val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}

class Http(
    val cliente: OkHttpClient = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build(),
    /** Pausas, em milissegundos, antes de repetir um pedido recusado por excesso. */
    private val pausas: List<Long> = listOf(1000, 2000),
) {
    suspend fun texto(
        endereco: String,
        parametros: Map<String, String> = emptyMap(),
        cabecalhos: Map<String, String> = emptyMap(),
        /** Em JSON. Com ele, o pedido é um envio. */
        corpo: String? = null,
    ): String {
        val url = endereco.toHttpUrl().newBuilder()
            .apply { parametros.forEach { (nome, valor) -> addQueryParameter(nome, valor) } }.build()
        val pedido = Request.Builder().url(url).header("User-Agent", agente(url.host))
            .apply { cabecalhos.forEach { (nome, valor) -> header(nome, valor) } }
            .apply { corpo?.let { post(it.toRequestBody("application/json".toMediaType())) } }.build()
        return executar(pedido) { it.body.string() }
    }

    suspend fun baixar(endereco: String, destino: File) {
        val pedido = Request.Builder().url(endereco).header("User-Agent", agente(endereco.toHttpUrl().host)).build()
        executar(pedido) { resposta ->
            destino.outputStream().use { saida -> resposta.body.byteStream().copyTo(saida) }
        }
    }

    private suspend fun <T> executar(pedido: Request, ler: (Response) -> T): T = withContext(Dispatchers.IO) {
        try {
            for (pausa in pausas) {
                cliente.newCall(pedido).execute().use { if (it.code != 429) return@withContext tratar(it, ler) }
                delay(pausa)
            }
            cliente.newCall(pedido).execute().use { tratar(it, ler) }
        } catch (e: ErroRede) {
            throw e
        } catch (e: IOException) {
            throw ErroRede("Sem conexão com a internet.", e)
        }
    }

    private fun <T> tratar(resposta: Response, ler: (Response) -> T): T =
        when (resposta.code) {
            in 200..299 -> ler(resposta)
            404 -> throw ErroRede("Título não encontrado.", codigo = 404)
            429 -> throw ErroRede("Muitas buscas seguidas. Tente de novo em instantes.", codigo = 429)
            else -> throw ErroRede("O serviço de busca falhou (${resposta.code}).", codigo = resposta.code)
        }

    companion object {
        /** A Wikimedia pede um endereço de contato, e sem ele permite só 10 pedidos por minuto. */
        fun agente(servidor: String) =
            if (wikimedia.containsMatchIn(servidor)) "VerELer/1.0 (+https://github.com/CaudaDeGato/filmes-series-livros)" else "VerELer/1.0 (Android)"

        private val wikimedia = Regex("(^|\\.)wiki(pedia|data|media)\\.org$")
    }
}

/** Resposta em formato inesperado também vira erro de rede, para não derrubar a tela. */
inline fun <reified T> lerJson(texto: String): T = try {
    json.decodeFromString<T>(texto)
} catch (e: SerializationException) {
    throw ErroRede("O serviço de busca respondeu de um jeito inesperado.", e)
}
