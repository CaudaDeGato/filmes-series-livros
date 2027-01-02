package app.vereler.dados

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

enum class Tema(val rotulo: String) { CLARO("Claro"), ESCURO("Escuro"), AMOLED("AMOLED") }

enum class CorDestaque(val rotulo: String, val argb: Long) {
    AZUL("Azul", 0xFF1A73E9), CIANO("Ciano", 0xFF0097B2), TURQUESA("Turquesa", 0xFF00887A),
    VERDE("Verde", 0xFF2D9E44), LIMA("Lima", 0xFF799A01), AMARELO("Amarelo", 0xFFD6A000),
    LARANJA("Laranja", 0xFFEF6C1A), VERMELHO("Vermelho", 0xFFDC3546), ROSA("Rosa", 0xFFD63384),
    VIOLETA("Violeta", 0xFF7C4DFF),
}

enum class Fonte(val rotulo: String) {
    ROBOTO("Roboto"), GOOGLE_SANS_FLEX("Google Sans Flex"), ARREDONDADA("Arredondada"),
    /** A letra escolhida nas configurações do aparelho. */
    SISTEMA("Sistema"),
}

@Serializable
data class Ajustes(
    /** Nulo até a primeira escolha: acompanha o claro ou escuro do aparelho. */
    val tema: Tema? = null,
    val cor: CorDestaque = CorDestaque.VIOLETA,
    val fonte: Fonte = Fonte.ROBOTO,
    val corDaCapa: Boolean = true,
    val ocultarSpoilers: Boolean = true,
    val avisarEpisodios: Boolean = true,
)

private val Context.loja by preferencesDataStore("ajustes")

class Preferencias(contexto: Context) {
    private val loja = contexto.loja

    val ajustes = loja.data.map(::ler)

    /** Fica fora de [Ajustes] para não ir no arquivo de backup. */
    val chaveTvdb = loja.data.map { it[CHAVE_TVDB].orEmpty() }

    suspend fun guardarChaveTvdb(chave: String) {
        loja.edit { if (chave.isEmpty()) it.remove(CHAVE_TVDB) else it[CHAVE_TVDB] = chave }
    }

    suspend fun mudar(mudanca: (Ajustes) -> Ajustes) {
        loja.edit { p ->
            val novo = mudanca(ler(p)) // lido dentro da gravação, para dois toques seguidos não se desfazerem
            novo.tema?.let { p[TEMA] = it.name } ?: p.remove(TEMA)
            p[COR] = novo.cor.name
            p[FONTE] = novo.fonte.name
            p[COR_DA_CAPA] = novo.corDaCapa
            p[SPOILERS] = novo.ocultarSpoilers
            p[AVISAR] = novo.avisarEpisodios
        }
    }

    private fun ler(p: Preferences) = Ajustes(
        tema = Tema.entries.firstOrNull { it.name == p[TEMA] },
        cor = CorDestaque.entries.firstOrNull { it.name == p[COR] } ?: CorDestaque.VIOLETA,
        fonte = Fonte.entries.firstOrNull { it.name == p[FONTE] } ?: Fonte.ROBOTO,
        corDaCapa = p[COR_DA_CAPA] ?: true,
        ocultarSpoilers = p[SPOILERS] ?: true,
        avisarEpisodios = p[AVISAR] ?: true,
    )

    private companion object {
        val TEMA = stringPreferencesKey("tema")
        val COR = stringPreferencesKey("cor")
        val FONTE = stringPreferencesKey("fonte")
        val COR_DA_CAPA = booleanPreferencesKey("cor_da_capa")
        val SPOILERS = booleanPreferencesKey("ocultar_spoilers")
        val CHAVE_TVDB = stringPreferencesKey("chave_tvdb")
        val AVISAR = booleanPreferencesKey("avisar_episodios")
    }
}
