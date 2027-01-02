package app.vereler.dados

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteColumn
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.AutoMigrationSpec
import java.time.LocalDate

class Conversores {
    @TypeConverter fun paraTexto(data: LocalDate?): String? = data?.toString()
    @TypeConverter fun paraData(texto: String?): LocalDate? = texto?.let(LocalDate::parse)
}

/** Os identificadores do TMDB, que o app deixou de usar, não valem para as fontes novas. */
@DeleteColumn.Entries(
    DeleteColumn("Colecao", "tmdbId"), DeleteColumn("Filme", "tmdbId"), DeleteColumn("Serie", "tmdbId"),
)
class SemTmdb : AutoMigrationSpec

@Database(
    version = 5,
    autoMigrations = [AutoMigration(from = 1, to = 2, spec = SemTmdb::class), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5)],
    entities = [
        Colecao::class, Filme::class, Serie::class, Episodio::class, Visto::class,
        Livro::class, Leitura::class, Saga::class, VolumeSaga::class, Personagem::class,
        Citacao::class, Lista::class, LivroNaLista::class, Emprestimo::class, Meta::class,
        Anotacao::class, Original::class,
    ],
)
@TypeConverters(Conversores::class)
abstract class Banco : RoomDatabase() {
    abstract fun filmes(): FilmesDao
    abstract fun livros(): LivrosDao
    abstract fun originais(): OriginaisDao
    abstract fun anotacoes(): AnotacoesDao
    abstract fun copia(): CopiaDao

    companion object {
        fun abrir(contexto: Context) = Room.databaseBuilder(contexto, Banco::class.java, "ver-e-ler.db").build()
    }
}
