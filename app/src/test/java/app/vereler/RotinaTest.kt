package app.vereler

import android.Manifest
import android.app.NotificationManager
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import app.vereler.dados.Episodio
import app.vereler.dados.Serie
import app.vereler.trabalho.RotinaDiaria
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** O Robolectric não inicia o WorkManager sozinho, como o Android faz. */
class AppComRotina : VerELer() {
    override fun onCreate() {
        WorkManagerTestInitHelper.initializeTestWorkManager(this)
        super.onCreate()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = AppComRotina::class, sdk = [35])
class RotinaTest {
    @Test fun `avisa uma vez e so com permissao`() = runBlocking {
        val app = contexto as VerELer
        val dao = app.banco.filmes()
        val hoje = LocalDate.now()
        val id = dao.inserir(Serie(tmdbId = 1, titulo = "Série", criadoEm = hoje))
        dao.inserirEpisodios(listOf(
            Episodio(serieId = id, temporada = 1, numero = 1, exibicao = hoje.minusDays(7)),
            Episodio(serieId = id, temporada = 1, numero = 2, titulo = "Segredo", exibicao = hoje),
        ))
        app.partes.filmes.marcarFaltantes(id, hoje) { it.numero == 1 }
        val avisos = shadowOf(app.getSystemService(NotificationManager::class.java))
        suspend fun rodar() = assertEquals(
            ListenableWorker.Result.success(), TestListenableWorkerBuilder.from(app, RotinaDiaria::class.java).build().let { (it as RotinaDiaria).doWork() },
        )

        app.partes.preferencias.mudar { it.copy(ocultarSpoilers = true, avisarEpisodios = true) }
        rodar()
        assertEquals(0, avisos.allNotifications.size)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        rodar()
        assertEquals("Episódio novo: T1 · E2", avisos.allNotifications.single().extras.getString("android.text"))
        app.getSystemService(NotificationManager::class.java).cancelAll()
        rodar()
        assertEquals(0, avisos.allNotifications.size)
    }
}
