package efm.gen

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

data class ClubSeed(val name: String, val short: String, val city: String, val region: String)
data class RegionGroup(val name: String, val regions: List<String>)
data class TownData(
    val regions: Map<String, List<String>>,
    val thirdLeagueGroups: List<RegionGroup>,
    val fourthLeagueGroups: List<RegionGroup>,
    val clubNamePatterns: List<String>,
)
data class NamePool(val first: List<String>, val last: List<String>)
data class NameData(val pools: Map<String, NamePool>, val aliases: Map<String, String>, val blocked: Set<String>) {
    /** Pula dla narodowości; kraje bez własnej puli korzystają z aliasu (np. Austria z niemieckiej). */
    fun poolFor(nationality: String): NamePool =
        pools[nationality] ?: aliases[nationality]?.let { pools[it] } ?: pools.getValue("POL")
}
data class TierSeed(val name: String, val size: Int)
data class CountrySeed(
    val code: String,
    val name: String,
    val strength: Int,
    val tiers: List<TierSeed>,
    val swaps: List<Int>,
    val springAutumn: Boolean,
    val winterBreak: Boolean,
    /** Narodowość -> waga; klucz równy [code] to zawodnicy krajowi. */
    val namePools: Map<String, Int>,
    val patterns: List<String>,
    val cities: List<String>,
    val parodies: List<ClubSeed>,
)

/** Wczytuje edytowalne pliki danych z resources/data. */
object DataFiles {
    private fun load(path: String): JsonObject {
        val stream = DataFiles::class.java.getResourceAsStream(path)
            ?: error("Brak pliku danych: $path")
        val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return Json.parseToJsonElement(text).jsonObject
    }

    private fun JsonObject.strings(key: String): List<String> =
        getValue(key).jsonArray.map { it.jsonPrimitive.content }

    fun polishClubs(): List<ClubSeed> = load("/data/pl/clubs.json").getValue("clubs").jsonArray.map {
        val o = it.jsonObject
        ClubSeed(
            name = o.getValue("name").jsonPrimitive.content,
            short = o.getValue("short").jsonPrimitive.content,
            city = o.getValue("city").jsonPrimitive.content,
            region = o.getValue("region").jsonPrimitive.content,
        )
    }

    fun polishTowns(): TownData {
        val root = load("/data/pl/towns.json")
        fun groups(key: String) = root.getValue(key).jsonArray.map {
            val o = it.jsonObject
            RegionGroup(o.getValue("name").jsonPrimitive.content, o.strings("regions"))
        }
        val regions = root.getValue("regions").jsonObject.mapValues { (_, v) ->
            v.jsonArray.map { it.jsonPrimitive.content }
        }
        return TownData(regions, groups("thirdLeagueGroups"), groups("fourthLeagueGroups"), root.strings("clubNamePatterns"))
    }

    fun names(): NameData {
        val root = load("/data/names/names.json")
        val pools = root.getValue("nationalities").jsonObject.mapValues { (_, v) ->
            val o = v.jsonObject
            NamePool(o.strings("first"), o.strings("last"))
        }
        val aliases = root["aliases"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
        return NameData(pools, aliases, root.strings("blocked").toSet())
    }

    fun countries(): List<CountrySeed> = load("/data/countries/countries.json").getValue("countries").jsonArray.map {
        val o = it.jsonObject
        val code = o.getValue("code").jsonPrimitive.content
        CountrySeed(
            code = code,
            name = o.getValue("name").jsonPrimitive.content,
            strength = o.getValue("strength").jsonPrimitive.int,
            tiers = o.getValue("tiers").jsonArray.map { t ->
                TierSeed(t.jsonObject.getValue("name").jsonPrimitive.content, t.jsonObject.getValue("size").jsonPrimitive.int)
            },
            swaps = o.getValue("swaps").jsonArray.map { s -> s.jsonPrimitive.int },
            springAutumn = o.getValue("calendar").jsonPrimitive.content == "SA",
            winterBreak = o.getValue("winterBreak").jsonPrimitive.boolean,
            namePools = o.getValue("namePools").jsonObject.mapValues { (_, v) -> v.jsonPrimitive.int },
            patterns = o.strings("patterns"),
            cities = o.strings("cities"),
            parodies = o.getValue("parodies").jsonArray.map { p ->
                val po = p.jsonObject
                ClubSeed(po.getValue("name").jsonPrimitive.content, po.getValue("short").jsonPrimitive.content,
                    po.getValue("city").jsonPrimitive.content, "")
            },
        )
    }
}
