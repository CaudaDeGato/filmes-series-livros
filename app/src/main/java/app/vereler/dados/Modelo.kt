@file:UseSerializers(DataSerializer::class)

package app.vereler.dados

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.ForeignKey.Companion.CASCADE
import androidx.room.ForeignKey.Companion.SET_NULL
import androidx.room.Index
import androidx.room.PrimaryKey
import app.vereler.rede.Textos
import app.vereler.rede.pareceIngles
import java.time.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

object DataSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

enum class Reacao(val rotulo: String) {
    BAIXO("Não gostei"), NEUTRO("Neutro"), CIMA("Gostei"), CORACAO("Amei");

    val pontos get() = ordinal + 1
}

/** O idioma em que os dados de um título aparecem. */
enum class Idioma(val rotulo: String, val codigo: String) {
    PORTUGUES("Português", "pt"), INGLES("Inglês", "en");

    val outro get() = if (this == PORTUGUES) INGLES else PORTUGUES
}

/** O que muda com o idioma em filmes, séries e livros. */
data class TextosGuardados(val titulo: String, val sinopse: String, val outroTitulo: String, val outraSinopse: String) {

    /** Passa os textos do outro idioma para a frente. [achados] só entra onde não há nada guardado. */
    fun trocar(para: Idioma, achados: Textos): TextosGuardados {
        // Antes de haver a escolha, a sinopse em inglês ocupava o lugar da que faltava em português.
        val jaEraInglesa = para == Idioma.INGLES && outraSinopse.isEmpty() && pareceIngles(sinopse)
        return TextosGuardados(
            titulo = outroTitulo.ifEmpty { achados.titulo.ifEmpty { titulo } },
            sinopse = if (jaEraInglesa) sinopse else outraSinopse.ifEmpty { achados.sinopse },
            outroTitulo = titulo,
            outraSinopse = if (jaEraInglesa) "" else sinopse,
        )
    }
}

// ---- Filmes e séries ----

enum class StatusFilme(val rotulo: String) {
    QUERO("Quero ver"), VENDO("Vendo"), ASSISTIDO("Assistido"), ABANDONADO("Abandonado")
}

/** Série de filmes (trilogia, coleção). */
@Serializable
@Entity(indices = [Index("catalogoId", unique = true)])
data class Colecao(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val catalogoId: Int? = null,
    val nome: String,
)

@Serializable
@Entity(
    indices = [Index("catalogoId", unique = true), Index("colecaoId")],
    foreignKeys = [ForeignKey(Colecao::class, ["id"], ["colecaoId"], onDelete = SET_NULL)],
)
data class Filme(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val catalogoId: Int? = null,
    val titulo: String,
    val sinopse: String = "",
    @ColumnInfo(defaultValue = "PORTUGUES") val idioma: Idioma = Idioma.PORTUGUES,
    /** Os textos no idioma que não está escolhido. Vazio enquanto não foram procurados. */
    @ColumnInfo(defaultValue = "") val outroTitulo: String = "",
    @ColumnInfo(defaultValue = "") val outraSinopse: String = "",
    val capa: String? = null,
    val fundo: String? = null,
    val cor: Int? = null,
    val duracao: Int? = null,
    val lancamento: LocalDate? = null,
    val status: StatusFilme = StatusFilme.QUERO,
    val reacao: Reacao? = null,
    val colecaoId: Long? = null,
    /** Quando o livro original foi procurado. Nulo enquanto falta procurar. */
    val originalEm: LocalDate? = null,
    val criadoEm: LocalDate,
) {
    /** Sem sinopse no idioma escolhido, vale a do outro. */
    val resumo get() = sinopse.ifEmpty { outraSinopse }
    val textos get() = TextosGuardados(titulo, sinopse, outroTitulo, outraSinopse)

    fun com(idioma: Idioma, t: TextosGuardados) =
        copy(idioma = idioma, titulo = t.titulo, sinopse = t.sinopse, outroTitulo = t.outroTitulo, outraSinopse = t.outraSinopse)
}

@Serializable
@Entity(indices = [Index("catalogoId", unique = true)])
data class Serie(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val catalogoId: Int? = null,
    val titulo: String,
    val sinopse: String = "",
    @ColumnInfo(defaultValue = "PORTUGUES") val idioma: Idioma = Idioma.PORTUGUES,
    /** Os textos no idioma que não está escolhido. Vazio enquanto não foram procurados. */
    @ColumnInfo(defaultValue = "") val outroTitulo: String = "",
    @ColumnInfo(defaultValue = "") val outraSinopse: String = "",
    val capa: String? = null,
    val fundo: String? = null,
    val cor: Int? = null,
    val tvdbId: Int? = null,
    /** Última vez em que nomes e resumos em português foram procurados nas fontes. */
    val portuguesEm: LocalDate? = null,
    val encerrada: Boolean = false,
    val abandonada: Boolean = false,
    /** Cada reassistida da série inteira é uma nova rodada. A primeira é a zero. */
    val rodada: Int = 0,
    /** Quando o livro original foi procurado. Nulo enquanto falta procurar. */
    val originalEm: LocalDate? = null,
    val criadoEm: LocalDate,
) {
    /** Sem sinopse no idioma escolhido, vale a do outro. */
    val resumo get() = sinopse.ifEmpty { outraSinopse }
    val textos get() = TextosGuardados(titulo, sinopse, outroTitulo, outraSinopse)

    fun com(idioma: Idioma, t: TextosGuardados) =
        copy(idioma = idioma, titulo = t.titulo, sinopse = t.sinopse, outroTitulo = t.outroTitulo, outraSinopse = t.outraSinopse)
}

@Serializable
@Entity(
    indices = [Index("serieId", "temporada", "numero", unique = true)],
    foreignKeys = [ForeignKey(Serie::class, ["id"], ["serieId"], onDelete = CASCADE)],
)
data class Episodio(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val serieId: Long,
    /** Zero são os especiais, que não contam no progresso. */
    val temporada: Int,
    val numero: Int,
    val titulo: String = "",
    val sinopse: String = "",
    @ColumnInfo(defaultValue = "") val tituloPt: String = "",
    @ColumnInfo(defaultValue = "") val sinopsePt: String = "",
    /** Feitos no aparelho; dão lugar aos textos em português que uma fonte vier a ter. */
    @ColumnInfo(defaultValue = "") val tituloTraduzido: String = "",
    @ColumnInfo(defaultValue = "") val sinopseTraduzida: String = "",
    val imagem: String? = null,
    val exibicao: LocalDate? = null,
    val duracao: Int? = null,
    val reacao: Reacao? = null,
    val avisado: Boolean = false,
) {
    /** Em português, o melhor texto que há: de uma fonte, traduzido no aparelho ou, na falta, em inglês. */
    fun nome(idioma: Idioma) = if (idioma == Idioma.INGLES) titulo else tituloPt.ifEmpty { tituloTraduzido.ifEmpty { titulo } }
    fun resumo(idioma: Idioma) = if (idioma == Idioma.INGLES) sinopse else sinopsePt.ifEmpty { sinopseTraduzida.ifEmpty { sinopse } }
    val faltaPortugues get() = (tituloPt.isEmpty() && titulo.isNotEmpty()) || (sinopsePt.isEmpty() && sinopse.isNotEmpty())
    val faltaTraduzir get() =
        (tituloPt.isEmpty() && tituloTraduzido.isEmpty() && titulo.isNotEmpty()) || (sinopsePt.isEmpty() && sinopseTraduzida.isEmpty() && sinopse.isNotEmpty())
    val traduzido get() = (tituloPt.isEmpty() && tituloTraduzido.isNotEmpty()) || (sinopsePt.isEmpty() && sinopseTraduzida.isNotEmpty())
}

/** Uma vez em que um filme ou episódio foi assistido. Sem data quando não se lembra. */
@Serializable
@Entity(
    indices = [Index("filmeId"), Index("episodioId")],
    foreignKeys = [
        ForeignKey(Filme::class, ["id"], ["filmeId"], onDelete = CASCADE),
        ForeignKey(Episodio::class, ["id"], ["episodioId"], onDelete = CASCADE),
    ],
)
data class Visto(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filmeId: Long? = null,
    val episodioId: Long? = null,
    val data: LocalDate? = null,
    val rodada: Int = 0,
)

data class EpisodioVisto(
    @Embedded val episodio: Episodio,
    val vezes: Int = 0,
    val vezesNaRodada: Int = 0,
    val ultimoVisto: Long? = null,
)

// ---- Livros ----

enum class StatusLivro(val rotulo: String) {
    QUERO("Quero ler"), LENDO("Lendo"), LIDO("Lido"), ABANDONADO("Abandonado")
}

enum class Formato(val rotulo: String) { FISICO("Físico"), EBOOK("E-book"), AUDIOLIVRO("Audiolivro") }

@Serializable
@Entity
data class Livro(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Identificador na fonte da busca, para não repetir livros. */
    val origem: String? = null,
    val titulo: String,
    val autores: String = "",
    val sinopse: String = "",
    val isbn: String? = null,
    val paginas: Int? = null,
    val ano: Int? = null,
    @ColumnInfo(defaultValue = "PORTUGUES") val idioma: Idioma = Idioma.PORTUGUES,
    /** Os textos no idioma que não está escolhido. Vazio enquanto não foram procurados. */
    @ColumnInfo(defaultValue = "") val outroTitulo: String = "",
    @ColumnInfo(defaultValue = "") val outraSinopse: String = "",
    val capa: String? = null,
    val cor: Int? = null,
    val status: StatusLivro = StatusLivro.QUERO,
    val reacao: Reacao? = null,
    val naEstante: Boolean = false,
    val criadoEm: LocalDate,
) {
    /** Sem sinopse no idioma escolhido, vale a do outro. */
    val resumo get() = sinopse.ifEmpty { outraSinopse }
    val textos get() = TextosGuardados(titulo, sinopse, outroTitulo, outraSinopse)

    fun com(idioma: Idioma, t: TextosGuardados) =
        copy(idioma = idioma, titulo = t.titulo, sinopse = t.sinopse, outroTitulo = t.outroTitulo, outraSinopse = t.outraSinopse)
}

@Serializable
@Entity(
    indices = [Index("livroId")],
    foreignKeys = [ForeignKey(Livro::class, ["id"], ["livroId"], onDelete = CASCADE)],
)
data class Leitura(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val livroId: Long,
    val inicio: LocalDate? = null,
    val fim: LocalDate? = null,
    val situacao: SituacaoLeitura = SituacaoLeitura.ABERTA,
    val formato: Formato? = null,
)

enum class SituacaoLeitura { ABERTA, CONCLUIDA, ABANDONADA }

/** Saga ou coletânea. */
@Serializable
@Entity
data class Saga(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val wikidata: String? = null,
    val nome: String,
)

/** Um volume da saga, esteja ou não entre os livros registrados. */
@Serializable
@Entity(
    indices = [Index("sagaId"), Index("livroId")],
    foreignKeys = [
        ForeignKey(Saga::class, ["id"], ["sagaId"], onDelete = CASCADE),
        ForeignKey(Livro::class, ["id"], ["livroId"], onDelete = SET_NULL),
    ],
)
data class VolumeSaga(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sagaId: Long,
    val ordem: Int,
    val titulo: String,
    val livroId: Long? = null,
)

@Serializable
@Entity(
    indices = [Index("livroId")],
    foreignKeys = [ForeignKey(Livro::class, ["id"], ["livroId"], onDelete = CASCADE)],
)
data class Personagem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val livroId: Long,
    val nome: String,
    val descricao: String = "",
)

@Serializable
@Entity(
    indices = [Index("livroId")],
    foreignKeys = [ForeignKey(Livro::class, ["id"], ["livroId"], onDelete = CASCADE)],
)
data class Citacao(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val livroId: Long,
    val texto: String,
    val pagina: String = "",
)

@Serializable
@Entity
data class Lista(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nome: String,
)

@Serializable
@Entity(
    primaryKeys = ["listaId", "livroId"],
    indices = [Index("livroId")],
    foreignKeys = [
        ForeignKey(Lista::class, ["id"], ["listaId"], onDelete = CASCADE),
        ForeignKey(Livro::class, ["id"], ["livroId"], onDelete = CASCADE),
    ],
)
data class LivroNaLista(val listaId: Long, val livroId: Long)

@Serializable
@Entity(
    indices = [Index("livroId")],
    foreignKeys = [ForeignKey(Livro::class, ["id"], ["livroId"], onDelete = CASCADE)],
)
data class Emprestimo(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val livroId: Long,
    val pessoa: String,
    /** Falso quando fui eu que peguei emprestado. */
    val emprestei: Boolean = true,
    val data: LocalDate,
    val devolvidoEm: LocalDate? = null,
)

@Serializable
@Entity
data class Meta(@PrimaryKey val ano: Int, val livros: Int)

// ---- Comum às duas partes ----

/** Um livro em que um filme ou uma série se baseia. Exatamente um dos dois é preenchido. */
@Serializable
@Entity(
    indices = [Index("filmeId"), Index("serieId"), Index("livroId")],
    foreignKeys = [
        ForeignKey(Filme::class, ["id"], ["filmeId"], onDelete = CASCADE),
        ForeignKey(Serie::class, ["id"], ["serieId"], onDelete = CASCADE),
        ForeignKey(Livro::class, ["id"], ["livroId"], onDelete = SET_NULL),
    ],
)
data class Original(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filmeId: Long? = null,
    val serieId: Long? = null,
    val wikidata: String,
    val titulo: String,
    val tituloIngles: String,
    val autores: String = "",
    /** O nome da saga, quando o título adapta a saga inteira e este é o primeiro livro dela. */
    val saga: String = "",
    /** O livro registrado no app, se houver. */
    val livroId: Long? = null,
    /** A pessoa disse que não quer ver este livro no título. */
    val dispensado: Boolean = false,
) {
    fun nome(idioma: Idioma) = if (idioma == Idioma.INGLES) tituloIngles else titulo
}

/** [lido] vale também durante uma releitura. */
data class OriginalCompleto(val original: Original, val livro: Livro?, val lido: Boolean) {
    /** Um livro abandonado não fica esperando leitura. */
    val paraLer get() = !lido && livro?.status != StatusLivro.ABANDONADO
}

/** Anotação datada. Exatamente um dos alvos é preenchido. */
@Serializable
@Entity(
    indices = [Index("livroId"), Index("filmeId"), Index("serieId"), Index("episodioId")],
    foreignKeys = [
        ForeignKey(Livro::class, ["id"], ["livroId"], onDelete = CASCADE),
        ForeignKey(Filme::class, ["id"], ["filmeId"], onDelete = CASCADE),
        ForeignKey(Serie::class, ["id"], ["serieId"], onDelete = CASCADE),
        ForeignKey(Episodio::class, ["id"], ["episodioId"], onDelete = CASCADE),
    ],
)
data class Anotacao(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val livroId: Long? = null,
    val filmeId: Long? = null,
    val serieId: Long? = null,
    val episodioId: Long? = null,
    val data: LocalDate,
    val texto: String,
)
