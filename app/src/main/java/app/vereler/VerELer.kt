package app.vereler

import android.app.Application
import android.content.Context
import app.vereler.dados.Backup
import app.vereler.dados.Banco
import app.vereler.dados.Capas
import app.vereler.dados.Preferencias
import app.vereler.dados.RepositorioFilmes
import app.vereler.dados.RepositorioLivros
import app.vereler.dados.RepositorioOriginais
import app.vereler.dados.Tradutor
import app.vereler.dados.TradutorDoAparelho
import app.vereler.rede.BuscaLivros
import app.vereler.rede.BuscaOriginais
import app.vereler.rede.BuscaSagas
import app.vereler.rede.Catalogo
import app.vereler.rede.Http
import app.vereler.rede.Portugues
import app.vereler.rede.TextosLivros
import app.vereler.rede.Tvdb
import app.vereler.rede.Wikidata
import app.vereler.rede.Wikipedia
import app.vereler.trabalho.RotinaDiaria
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first

open class VerELer : Application() {
    val banco by lazy { Banco.abrir(this) }
    val partes by lazy { Partes(this, banco) }

    override fun onCreate() {
        super.onCreate()
        RotinaDiaria.agendar(this)
    }
}

/** Liga as partes do app entre si. */
class Partes(contexto: Context, banco: Banco, http: Http = Http(), tradutor: Tradutor = TradutorDoAparelho()) {
    val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val preferencias = Preferencias(contexto)
    val capas = Capas(contexto, http)
    private val wikidata = Wikidata(http)
    private val wikipedia = Wikipedia(http)
    val catalogo = Catalogo(http, wikidata, wikipedia = wikipedia)
    val buscaLivros = BuscaLivros(http)
    val tvdb = Tvdb(http, { preferencias.chaveTvdb.first() })
    val filmes = RepositorioFilmes(banco, catalogo, capas, Portugues(http, wikidata, tvdb), tradutor)
    private val textosLivros = TextosLivros(buscaLivros, wikidata, wikipedia)
    val livros = RepositorioLivros(banco, buscaLivros, BuscaSagas(wikidata), textosLivros, capas)
    val originais = RepositorioOriginais(banco, BuscaOriginais(wikidata, wikipedia), textosLivros)
    val copia = banco.copia()
    val backup = Backup(copia, capas, preferencias, contexto.cacheDir)
}
