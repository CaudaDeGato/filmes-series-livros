package app.vereler.trabalho

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.vereler.MainActivity
import app.vereler.R
import app.vereler.VerELer
import app.vereler.dados.EpisodioVisto
import app.vereler.dados.Idioma
import app.vereler.dados.StatusFilme
import app.vereler.dominio.SerieCompleta
import app.vereler.dominio.StatusSerie
import app.vereler.dominio.codigo
import java.io.IOException
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/** Uma vez por dia, atualiza as datas das séries em andamento e avisa dos episódios novos. */
class RotinaDiaria(contexto: Context, parametros: WorkerParameters) : CoroutineWorker(contexto, parametros) {
    override suspend fun doWork(): Result {
        val app = (applicationContext as VerELer).partes
        val hoje = LocalDate.now()
        try {
            app.filmes.lerSeries()
                .filter { it.serie.catalogoId != null && !it.serie.encerrada && it.status != StatusSerie.ABANDONADO }
                .forEach { app.filmes.atualizarSerie(it.serie.id) }
            app.filmes.lerSeries().filter(app.filmes::deveBuscarPortugues).forEach { app.filmes.buscarPortugues(it.serie.id) }
            app.filmes.filmes.first()
                .filter {
                    val porEstrear = it.status == StatusFilme.QUERO && (it.lancamento == null || it.lancamento >= hoje)
                    // A Wikipédia pode ter recusado o pedido quando o filme foi adicionado.
                    it.catalogoId != null && (porEstrear || (it.capa == null && it.sinopse.isEmpty()))
                }
                .forEach { app.filmes.atualizarFilme(it.id) }
            app.originais.procurarPendentes()
        } catch (_: IOException) {
            // Sem internet: os avisos usam as datas já guardadas.
        }
        val ajustes = app.preferencias.ajustes.first()
        if (ajustes.avisarEpisodios) {
            val novos = app.filmes.lerSeries().mapNotNull { s -> episodiosParaAvisar(s, hoje).takeIf { it.isNotEmpty() }?.let { s to it } }
            if (novos.isNotEmpty() && avisar(applicationContext, novos, ajustes.ocultarSpoilers)) {
                app.filmes.marcarAvisados(novos.flatMap { (_, e) -> e.map { it.episodio.id } })
            }
        }
        app.capas.limpar(app.copia.ler().capas())
        return Result.success()
    }

    companion object {
        fun agendar(contexto: Context) {
            val agora = LocalDateTime.now()
            val hoje9h = agora.toLocalDate().atTime(LocalTime.of(9, 0))
            val proxima = if (agora < hoje9h) hoje9h else hoje9h.plusDays(1)
            val pedido = PeriodicWorkRequestBuilder<RotinaDiaria>(1, TimeUnit.DAYS)
                .setInitialDelay(Duration.between(agora, proxima).toMinutes(), TimeUnit.MINUTES).build()
            WorkManager.getInstance(contexto)
                .enqueueUniquePeriodicWork("rotina-diaria", ExistingPeriodicWorkPolicy.KEEP, pedido)
        }
    }
}

/** Só séries que estão sendo acompanhadas, e só episódios dos últimos três dias. */
fun episodiosParaAvisar(serie: SerieCompleta, hoje: LocalDate): List<EpisodioVisto> {
    if (serie.status != StatusSerie.VENDO && serie.status != StatusSerie.EM_DIA) return emptyList()
    return serie.episodios.filter {
        val dia = it.episodio.exibicao
        it.episodio.temporada > 0 && it.vezes == 0 && !it.episodio.avisado && dia != null && dia <= hoje && dia > hoje.minusDays(3)
    }
}

private const val CANAL = "episodios"

/** Falso quando o aparelho não permite notificações. */
private fun avisar(contexto: Context, novos: List<Pair<SerieCompleta, List<EpisodioVisto>>>, ocultarSpoilers: Boolean): Boolean {
    val permitido = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(contexto, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val gerente = NotificationManagerCompat.from(contexto)
    if (!permitido || !gerente.areNotificationsEnabled()) return false
    gerente.createNotificationChannel(
        NotificationChannelCompat.Builder(CANAL, NotificationManagerCompat.IMPORTANCE_DEFAULT).setName("Episódios novos").build(),
    )
    novos.forEach { (serie, episodios) ->
        val intencao = Intent(contexto, MainActivity::class.java).putExtra(MainActivity.SERIE, serie.serie.id)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        gerente.notify(
            serie.serie.id.toInt(),
            NotificationCompat.Builder(contexto, CANAL).setSmallIcon(R.drawable.ic_aviso)
                .setContentTitle(serie.serie.titulo).setContentText(textoDoAviso(episodios, ocultarSpoilers, serie.serie.idioma)).setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        contexto, serie.serie.id.toInt(), intencao,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                ).build(),
        )
    }
    return true
}

fun textoDoAviso(episodios: List<EpisodioVisto>, ocultarSpoilers: Boolean, idioma: Idioma = Idioma.PORTUGUES): String {
    val primeiro = episodios.first().episodio
    return when {
        episodios.size > 1 -> "${episodios.size} episódios novos, a partir de ${primeiro.codigo()}"
        ocultarSpoilers || primeiro.nome(idioma).isBlank() -> "Episódio novo: ${primeiro.codigo()}"
        else -> "Episódio novo: ${primeiro.codigo()}, ${primeiro.nome(idioma)}"
    }
}
