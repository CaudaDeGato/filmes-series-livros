package app.vereler.rede

import app.vereler.dominio.normalizar
import java.time.DateTimeException
import java.time.LocalDate

/**
 * Lê os episódios de um artigo da Wikipédia em português. Eles ficam em blocos `{{Lista de episódio | campo = valor }}`,
 * um por episódio, sob o título da temporada ou em um artigo só dela.
 */
internal fun episodiosDoArtigo(artigo: String, wikitexto: String): List<EpisodioAchado> {
    val texto = wikitexto.replace(comentario, "")
    var temporada = temporadaEm(artigo)
    var nivel = 0
    val lidos = mutableListOf<Lido>()
    for (marca in marcas.findAll(texto)) {
        if (marca.value.startsWith("=")) {
            val novoNivel = marca.value.takeWhile { it == '=' }.length
            val nova = temporadaEm(marca.value)
            // "Parte 1", dentro de uma temporada, continua nela; "Especiais", ao lado, não.
            if (nova != null) { temporada = nova; nivel = novoNivel } else if (novoNivel <= nivel) temporada = null
            continue
        }
        val campos = camposDoBloco(texto, marca.range.first) ?: continue
        fun campo(vararg nomes: String) = nomes.firstNotNullOfOrNull { campos[it]?.takeIf(String::isNotBlank) }.orEmpty()
        val (original, entreParenteses) = separarTraducao(semMarcacao(campo("titulo", "title")))
        val alternativos = nomesAlternativos(campo("tituloalter", "tituloalternativo", "rtitle"))
        lidos += Lido(
            temporada, inteiro(campo("numeroepisodio2", "episodenumber2")), inteiro(campo("numeroepisodio", "episodenumber")),
            EpisodioAchado(
                original = original, dia = dataEm(campo("datatransmissaooriginal", "originalairdate")),
                titulo = listOf(nomeLimpo(campo("titulobr")), alternativos.first, entreParenteses, nomeLimpo(campo("titulopt")), alternativos.second)
                    .firstOrNull { it.isNotEmpty() }.orEmpty(),
                sinopse = semMarcacao(campo("sinopse", "shortsummary")),
            ),
        )
    }
    return lidos.map { l ->
        // Sem o número na temporada, o geral só serve descontando as temporadas anteriores.
        val primeiro = if (l.temporada == 1) 1 else lidos.filter { it.temporada == l.temporada }.mapNotNull { it.geral }.minOrNull() ?: 1
        l.episodio.copy(temporada = l.temporada, numero = l.naTemporada ?: l.geral?.let { it - primeiro + 1 })
    }
}

/** Artigos incluídos dentro de outro, como `{{:Friends (1.ª temporada)}}` na lista de episódios. */
internal fun artigosIncluidos(wikitexto: String): List<String> =
    incluido.findAll(wikitexto).map { it.groupValues[1].trim().replace('_', ' ') }.distinct().toList()

private class Lido(val temporada: Int?, val naTemporada: Int?, val geral: Int?, val episodio: EpisodioAchado)

private fun temporadaEm(titulo: String): Int? {
    val texto = titulo.lowercase()
    val numero = numeroAntes.find(texto)?.groupValues?.get(1) ?: numeroDepois.find(texto)?.groupValues?.get(1)
    return numero?.toIntOrNull() ?: ordinais.indexOfFirst { Regex("\\b$it temporada").containsMatchIn(normalizar(titulo)) }.takeIf { it >= 0 }?.plus(1)
}

/** Separa os campos pela barra, sem contar as que ficam dentro de ligações e de outras predefinições. */
private fun camposDoBloco(texto: String, inicio: Int): Map<String, String>? {
    val partes = mutableListOf<String>()
    var nivel = 0
    var i = inicio + 2
    var comeco = i
    while (i < texto.length) {
        when {
            texto.startsWith("{{", i) || texto.startsWith("[[", i) -> { nivel++; i += 2 }
            texto.startsWith("}}", i) && nivel == 0 -> {
                partes += texto.substring(comeco, i)
                return partes.drop(1).filter { '=' in it }.associate { normalizar(it.substringBefore('=')).replace(" ", "") to it.substringAfter('=').trim() }
            }
            texto.startsWith("}}", i) || texto.startsWith("]]", i) -> { if (nivel > 0) nivel--; i += 2 }
            texto[i] == '|' && nivel == 0 -> { partes += texto.substring(comeco, i); i++; comeco = i }
            else -> i++
        }
    }
    return null
}

private fun semMarcacao(valor: String): String {
    var texto = valor.replace(referencia, "").replace(quebra, "\n").replace(etiqueta, "")
    while (true) { // as predefinições de dentro saem primeiro
        val novo = texto.replace(predefinicao) { m ->
            val partes = m.groupValues[1].split("|")
            if (normalizar(partes.first()) in soAparencia) partes.last().substringAfter("1=") else if (partes.first() == "'") "'" else ""
        }
        if (novo == texto) break
        texto = novo
    }
    return texto.replace(arquivo, "").replace(ligacao, "$1").replace(ligacaoExterna, "$1").replace(destaque, "")
        .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&amp;", "&").replace("\u200b", "")
        .replace(Regex("[ \\t]+"), " ").replace(Regex(" *\\n\\s*"), "\n").trim()
}

private fun nomeLimpo(valor: String): String {
    var nome = semMarcacao(valor).lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().replace(pais, "").trim()
    if (nome.startsWith("(") && nome.endsWith(")")) nome = nome.drop(1).dropLast(1)
    return nome.trim(' ', '"', '“', '”')
}

/** O nome no Brasil (ou sem país) e o de Portugal. */
private fun nomesAlternativos(valor: String): Pair<String, String> {
    val linhas = semMarcacao(valor).lines().filter { it.isNotBlank() }
    val (dePortugal, outras) = linhas.partition { Regex("\\b(PT|Portugal)\\b").containsMatchIn(it) && !doBrasil.containsMatchIn(it) }
    return nomeLimpo(outras.firstOrNull { doBrasil.containsMatchIn(it) } ?: outras.firstOrNull().orEmpty()) to nomeLimpo(dePortugal.firstOrNull().orEmpty())
}

/** "Pilot (Piloto)" traz os dois nomes; em "Finale (Part 1)", os parênteses são do próprio nome. */
private fun separarTraducao(titulo: String): Pair<String, String> {
    val junto = titulo.replace("\n", " ").trim(' ', '"', '“', '”')
    val m = comParenteses.find(junto) ?: return junto to ""
    val (original, dentro) = m.destructured
    if (Regex("^(part[es]?\\b|\\d|[ivx]+$)", RegexOption.IGNORE_CASE).containsMatchIn(dentro)) return junto to ""
    return original.trim(' ', '"') to nomeLimpo(dentro)
}

private fun inteiro(valor: String) = Regex("\\d+").find(semMarcacao(valor))?.value?.toIntOrNull()

private fun dataEm(valor: String): LocalDate? = try {
    dataDaPredefinicao.find(valor)?.destructured?.let { (a, m, d) -> LocalDate.of(a.toInt(), m.toInt(), d.toInt()) }
        ?: dataPorExtenso.find(semMarcacao(valor).lowercase())?.destructured?.let { (d, m, a) ->
            meses.indexOfFirst { m.startsWith(it) }.takeIf { it >= 0 }?.let { LocalDate.of(a.toInt(), it + 1, d.toInt()) }
        }
} catch (_: DateTimeException) {
    null
}

private val comentario = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
private val marcas = Regex("^=+[^\\n]+=+\\s*$|\\{\\{\\s*(?:lista de epis[oó]dio|episode list)(?:/sublista|/sublist)?\\s*(?=\\|)", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))
private val incluido = Regex("\\{\\{:([^|{}]+?)(?:\\|[^{}]*)?\\}\\}")
private val numeroAntes = Regex("(\\d+)\\s*\\.?\\s*[ªaº]?\\s*temporada")
private val numeroDepois = Regex("temporada\\s*(\\d+)")
private val ordinais = listOf("primeira", "segunda", "terceira", "quarta", "quinta", "sexta", "setima", "oitava", "nona", "decima")
private val referencia = Regex("<ref[^>]*/>|<ref.*?</ref>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
private val quebra = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
private val etiqueta = Regex("</?[a-zA-Z][^>]*>")
private val predefinicao = Regex("\\{\\{([^{}]*)\\}\\}")
private val soAparencia = setOf("nowrap", "lang", "small", "nobr", "ill", "ligar interlink", "aspas", "langx", "nobold")
private val arquivo = Regex("\\[\\[(?:Ficheiro|Arquivo|File|Imagem|Image):[^\\[\\]]*\\]\\]", RegexOption.IGNORE_CASE)
private val ligacao = Regex("\\[\\[(?:[^\\[\\]|]*\\|)?([^\\[\\]]*)\\]\\]")
private val ligacaoExterna = Regex("\\[https?://\\S+ ([^\\]]*)\\]")
private val destaque = Regex("'{2,}")
private val pais = Regex("\\s*\\((?:BRA?|PR?T|Brasil|Portugal)(?:[ /,e]+(?:BRA?|PR?T|Brasil|Portugal))*\\)")
private val doBrasil = Regex("\\b(BRA?|Brasil)\\b")
private val comParenteses = Regex("^(.+?)\\s*\\(([^()]+)\\)$")
private val dataDaPredefinicao = Regex("\\|\\s*(\\d{4})\\s*\\|\\s*(\\d{1,2})\\s*\\|\\s*(\\d{1,2})\\b")
private val dataPorExtenso = Regex("(\\d{1,2})\\.?º?\\s+de\\s+(\\p{L}+)\\s+de\\s+(\\d{4})")
private val meses = listOf("jan", "fev", "mar", "abr", "mai", "jun", "jul", "ago", "set", "out", "nov", "dez")
