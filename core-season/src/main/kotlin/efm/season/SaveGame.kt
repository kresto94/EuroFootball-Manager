package efm.season

import com.esotericsoftware.kryo.Kryo
import com.esotericsoftware.kryo.Serializer
import com.esotericsoftware.kryo.io.Input
import com.esotericsoftware.kryo.io.Output
import com.esotericsoftware.kryo.util.DefaultInstantiatorStrategy
import org.objenesis.strategy.StdInstantiatorStrategy
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/** Nagłówek pliku zapisu: pokazywany na ekranie startowym bez wczytywania całej gry. */
data class SaveInfo(
    val version: Int,
    val date: LocalDate,
    val clubName: String?,
    val managerName: String?,
    val savedAtMillis: Long,
)

/**
 * Zapis i odczyt całej gry (GDD: Zapis i odczyt). Zapisywany jest cały graf obiektów [Game] – świat, sezony,
 * puchary, reprezentacje, kariera, skrzynka – przez Kryo, skompresowany. Pola z funkcjami (podgląd meczu
 * w interfejsie) są oznaczone `@Transient` i po odczycie trzeba je ustawić na nowo.
 *
 * Format: "EFMS", wersja, nagłówek ([SaveInfo]), dane Kryo po kompresji Deflate.
 */
object SaveGame {
    /**
     * 2: pola zapisywane po nazwach (CompatibleFieldSerializer), więc nowe pola w kolejnych wersjach gry
     * nie psują starych zapisów. Uwaga: obiekty powstają bez konstruktora (Objenesis), więc pole dodane później
     * ma po odczycie starego zapisu wartość null/0, a nie domyślną z Kotlina: nowe pola muszą być nullable
     * albo uzupełniane w [Game.afterLoad]. Zapisy wersji 1 nie są wczytywane.
     */
    const val VERSION = 2
    private const val MAGIC = 0x45464D53 // "EFMS"

    private fun kryo(): Kryo = Kryo().apply {
        isRegistrationRequired = false
        references = true
        // Klasy bez konstruktora bezargumentowego (klasy Kotlina) tworzone przez Objenesis.
        instantiatorStrategy = DefaultInstantiatorStrategy(StdInstantiatorStrategy())
        setDefaultSerializer(com.esotericsoftware.kryo.serializers.CompatibleFieldSerializer::class.java)
        addDefaultSerializer(java.util.Random::class.java, JdkRandomSerializer())
    }

    fun write(game: Game, out: OutputStream) {
        val data = DataOutputStream(out)
        data.writeInt(MAGIC)
        data.writeInt(VERSION)
        val info = info(game)
        data.writeLong(info.date.toEpochDay())
        data.writeUTF(info.clubName ?: "")
        data.writeUTF(info.managerName ?: "")
        data.writeLong(info.savedAtMillis)
        data.flush()
        val deflate = DeflaterOutputStream(out, java.util.zip.Deflater(1), 1 shl 16)
        val output = Output(deflate, 1 shl 16)
        kryo().writeObject(output, game)
        output.flush()
        deflate.finish()
        deflate.flush()
    }

    fun readInfo(input: InputStream): SaveInfo {
        val data = DataInputStream(input)
        require(data.readInt() == MAGIC) { "To nie jest plik zapisu gry" }
        val version = data.readInt()
        val date = LocalDate.ofEpochDay(data.readLong())
        val club = data.readUTF().ifEmpty { null }
        val manager = data.readUTF().ifEmpty { null }
        return SaveInfo(version, date, club, manager, data.readLong())
    }

    fun read(input: InputStream): Game {
        val info = readInfo(input)
        require(info.version == VERSION) { "Zapis z innej wersji gry (${info.version}, obsługiwana $VERSION)" }
        val inflate = InflaterInputStream(input, java.util.zip.Inflater(), 1 shl 16)
        return kryo().readObject(Input(inflate, 1 shl 16), Game::class.java)
    }

    fun info(game: Game) = SaveInfo(
        VERSION,
        game.date,
        game.userClubId?.let { game.world.club(it).name },
        game.userManager?.name,
        System.currentTimeMillis(),
    )

    /** java.util.Random nie da się odczytać bez refleksji na klasach JDK: zapisujemy nowe ziarno z tego generatora. */
    private class JdkRandomSerializer : Serializer<java.util.Random>() {
        override fun write(kryo: Kryo, output: Output, r: java.util.Random) = output.writeLong(r.nextLong())
        override fun read(kryo: Kryo, input: Input, type: Class<out java.util.Random>): java.util.Random = java.util.Random(input.readLong())
    }
}
