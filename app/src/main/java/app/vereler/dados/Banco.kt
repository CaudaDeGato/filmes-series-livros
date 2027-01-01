package app.vereler.dados

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import java.time.LocalDate

class Conversores {
    @TypeConverter fun paraTexto(data: LocalDate?): String? = data?.toString()
    @TypeConverter fun paraData(texto: String?): LocalDate? = texto?.let(LocalDate::parse)
}

@Database(
    version = 1,
    entities = [
        Colecao::class, Filme::class, Serie::class, Episodio::class, Visto::class,
        Livro::class, Leitura::class, Saga::class, VolumeSaga::class, Personagem::class,
        Citacao::class, Lista::class, LivroNaLista::class, Emprestimo::class, Meta::class,
        Anotacao::class,
    ],
)
@TypeConverters(Conversores::class)
abstract class Banco : RoomDatabase() {
    abstract fun filmes(): FilmesDao
    abstract fun livros(): LivrosDao
    abstract fun anotacoes(): AnotacoesDao
    abstract fun copia(): CopiaDao

    companion object {
        fun abrir(contexto: Context) = Room.databaseBuilder(contexto, Banco::class.java, "ver-e-ler.db").build()
    }
}
