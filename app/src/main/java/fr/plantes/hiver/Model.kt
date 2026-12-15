package fr.plantes.hiver

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt

/** Taille du pot : un grand pot garde l'eau plus longtemps → intervalle plus long. */
enum class PotSize(val label: String, val detail: String, val factor: Double) {
    S("S", "< 12 cm", 0.7),
    M("M", "12-20 cm", 1.0),
    L("L", "20-30 cm", 1.3),
    XL("XL", "> 30 cm", 1.6)
}

/** baseDays = intervalle d'hiver en intérieur chauffé, pour un pot moyen (M). */
data class Species(
    val id: String,
    val name: String,
    val emoji: String,
    val baseDays: Int,
    val tip: String
)

object Catalog {
    val all: List<Species> = listOf(
        Species("agrumes", "Agrumes (citronnier, oranger…)", "🍋", 10, "Terreau sec en surface avant d'arroser. Eau à température ambiante."),
        Species("aloe", "Aloe vera", "🌵", 28, "Très peu en hiver : le substrat doit sécher complètement."),
        Species("anthurium", "Anthurium", "❤️", 8, "Garder légèrement humide, jamais détrempé."),
        Species("areca", "Areca", "🌴", 8, "Aime l'humidité ambiante : brumiser les feuilles."),
        Species("aromatiques", "Aromatiques (basilic, persil…)", "🌱", 4, "Petits pots : sèchent vite près d'un radiateur."),
        Species("begonia", "Bégonia", "🌸", 8, "Arroser au pied, sans mouiller les feuilles."),
        Species("bougainvillier", "Bougainvillier (hivernage)", "🌺", 21, "Repos hivernal au frais : presque sec."),
        Species("cactus", "Cactus", "🌵", 40, "Repos hivernal : quasiment pas d'eau jusqu'au printemps."),
        Species("calathea", "Calathea", "🍃", 7, "Eau non calcaire, terreau toujours frais."),
        Species("chlorophytum", "Chlorophytum (plante araignée)", "🕷️", 9, "Tolère bien un oubli."),
        Species("citronnier", "Citronnier", "🍋", 10, "Hors gel et lumineux. Arroser quand le terreau est sec sur 3 cm, sans laisser d'eau dans la soucoupe."),
        Species("croton", "Croton", "🍂", 8, "Craint le sec et les courants d'air."),
        Species("mandevilla", "Dipladénia / Mandevilla", "🌺", 14, "Repos au frais, arrosage réduit."),
        Species("dracaena", "Dracaena", "🌿", 14, "Laisser sécher la moitié du pot."),
        Species("ficus_benjamina", "Ficus benjamina", "🌳", 9, "Perd ses feuilles si trop d'eau ou s'il est déplacé."),
        Species("ficus_elastica", "Ficus elastica (caoutchouc)", "🌳", 12, "Laisser sécher les 3 premiers cm."),
        Species("ficus_lyrata", "Ficus lyrata", "🌳", 12, "Arrosage copieux mais espacé."),
        Species("fougere", "Fougère", "🌿", 5, "Ne jamais laisser sécher complètement."),
        Species("fuchsia", "Fuchsia (hivernage)", "🌸", 21, "Au frais et à peine humide en hiver."),
        Species("geranium", "Géranium / pélargonium (hivernage)", "🌺", 21, "Hivernage presque au sec, au frais et à la lumière."),
        Species("geranium_citronnelle", "Géranium citronnelle (hivernage)", "🌿", 14, "Moins sec qu'un géranium classique s'il garde ses feuilles. Au frais et à la lumière."),
        Species("gerbera", "Gerbera", "🌼", 7, "Terreau frais mais pas détrempé. Arroser au bord du pot, pas sur le cœur de la plante."),
        Species("griffe_sorciere", "Griffe de sorcière (hivernage)", "🌵", 30, "Plante grasse : presque au sec tout l'hiver, hors gel."),
        Species("kentia", "Kentia", "🌴", 10, "Garder frais mais bien drainé."),
        Species("laurier_rose", "Laurier-rose (hivernage)", "🌸", 14, "Hors gel, peu d'eau en hiver."),
        Species("lavande", "Lavande (hivernage)", "💜", 21, "Craint l'excès d'eau : très peu en hiver."),
        Species("monstera", "Monstera", "🌿", 10, "Laisser sécher les 3 premiers cm entre deux arrosages."),
        Species("oiseau_paradis", "Oiseau de paradis (Strelitzia)", "🦜", 12, "Laisser sécher le dessus du pot. Il craint l'eau stagnante."),
        Species("olivier", "Olivier (hivernage)", "🫒", 21, "Peu d'eau en hiver, jamais de soucoupe pleine."),
        Species("orchidee", "Orchidée (Phalaenopsis)", "🌸", 9, "Tremper le pot 10 min puis bien égoutter."),
        Species("peperomia", "Peperomia", "🍀", 14, "Feuilles charnues : supporte le sec."),
        Species("petunia", "Pétunia (hivernage)", "🌸", 10, "Rabattu et au frais : garder à peine humide."),
        Species("philodendron", "Philodendron", "🌿", 10, "Laisser sécher en surface."),
        Species("pilea", "Pilea", "🪙", 9, "Arroser quand le terreau est sec sur 2 cm."),
        Species("succulentes", "Plantes grasses", "🪴", 21, "Arroser seulement quand le substrat est totalement sec."),
        Species("pothos", "Pothos", "🍃", 10, "Les feuilles qui tombent signalent la soif."),
        Species("sansevieria", "Sansevieria", "🗡️", 30, "Ultra résistante : l'excès d'eau est son seul ennemi."),
        Species("schefflera", "Schefflera", "🌿", 12, "Laisser sécher entre deux arrosages."),
        Species("spathiphyllum", "Spathiphyllum", "🤍", 7, "Il s'affaisse quand il a soif, puis se redresse vite."),
        Species("verveine_citron", "Verveine citronnelle (hivernage)", "🍋", 21, "Elle perd ses feuilles en hiver, c'est normal. Juste de quoi éviter que la motte sèche complètement."),
        Species("yucca", "Yucca", "🌴", 21, "Très peu d'eau en hiver."),
        Species("zamioculcas", "Zamioculcas", "🌿", 28, "Ses rhizomes stockent l'eau : arrosage rare."),
        Species("autre", "Autre plante", "🪴", 10, "Arroser quand le terreau est sec sur 2-3 cm.")
    )

    fun byId(id: String): Species = all.firstOrNull { it.id == id } ?: all.last()
}

fun computedInterval(species: Species, pot: PotSize): Int =
    max(2, (species.baseDays * pot.factor).roundToInt())

data class Plant(
    val id: String,
    val name: String,
    val speciesId: String,
    val pot: PotSize,
    val customDays: Int?,      // intervalle forcé à la main (null = calculé)
    val photoPath: String?,
    val lastWatered: Long,     // epoch ms
    val snoozeUntil: Long?     // rappel reporté jusqu'à (epoch ms)
) {
    val species: Species get() = Catalog.byId(speciesId)
    val intervalDays: Int get() = customDays ?: computedInterval(species, pot)

    fun lastWateredDate(): LocalDate =
        Instant.ofEpochMilli(lastWatered).atZone(ZoneId.systemDefault()).toLocalDate()

    fun nextDueDate(): LocalDate = lastWateredDate().plusDays(intervalDays.toLong())

    fun daysLeft(today: LocalDate = LocalDate.now()): Long =
        ChronoUnit.DAYS.between(today, nextDueDate())

    fun isDue(today: LocalDate = LocalDate.now()): Boolean = daysLeft(today) <= 0

    /** 1 = vient d'être arrosée, 0 = à arroser. */
    fun waterLevel(today: LocalDate = LocalDate.now()): Float {
        val left = daysLeft(today).coerceIn(0L, intervalDays.toLong())
        return left.toFloat() / intervalDays.toFloat()
    }
}

/** Stockage local en JSON dans le dossier privé de l'appli. */
object PlantStore {
    private const val FILE = "plants.json"
    private val lock = Any()

    fun load(ctx: Context): List<Plant> = synchronized(lock) {
        val f = File(ctx.filesDir, FILE)
        if (!f.exists()) return emptyList()
        try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun save(ctx: Context, plants: List<Plant>) {
        synchronized(lock) {
            val arr = JSONArray()
            plants.forEach { arr.put(toJson(it)) }
            val tmp = File(ctx.filesDir, "$FILE.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(File(ctx.filesDir, FILE))
        }
    }

    fun update(ctx: Context, transform: (List<Plant>) -> List<Plant>): List<Plant> =
        synchronized(lock) {
            val updated = transform(load(ctx))
            save(ctx, updated)
            updated
        }

    private fun toJson(p: Plant): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("species", p.speciesId)
        put("pot", p.pot.name)
        put("lastWatered", p.lastWatered)
        p.customDays?.let { put("customDays", it) }
        p.photoPath?.let { put("photo", it) }
        p.snoozeUntil?.let { put("snoozeUntil", it) }
    }

    private fun fromJson(o: JSONObject): Plant = Plant(
        id = o.getString("id"),
        name = o.optString("name", "Plante"),
        speciesId = o.optString("species", "autre"),
        pot = runCatching { PotSize.valueOf(o.optString("pot", "M")) }.getOrDefault(PotSize.M),
        customDays = if (o.has("customDays")) o.getInt("customDays") else null,
        photoPath = if (o.has("photo")) o.getString("photo") else null,
        lastWatered = o.optLong("lastWatered", System.currentTimeMillis()),
        snoozeUntil = if (o.has("snoozeUntil")) o.getLong("snoozeUntil") else null
    )
}

object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun hour(ctx: Context): Int = sp(ctx).getInt("hour", 9)
    fun minute(ctx: Context): Int = sp(ctx).getInt("minute", 0)
    fun setTime(ctx: Context, hour: Int, minute: Int) {
        sp(ctx).edit().putInt("hour", hour).putInt("minute", minute).apply()
    }
}
