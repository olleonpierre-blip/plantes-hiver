package fr.plantes.hiver

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Taille du pot. litres = volume approximatif du pot (pour estimer l'eau à apporter).
 * factor : un grand pot garde l'eau plus longtemps → intervalle plus long.
 */
enum class PotSize(val label: String, val detail: String, val factor: Double, val litres: Double) {
    S("S", "< 12 cm", 0.75, 0.5),
    M("M", "12-20 cm", 1.0, 2.0),
    L("L", "20-30 cm", 1.25, 6.0),
    XL("XL", "> 30 cm", 1.5, 15.0)
}

/**
 * Emplacement de la plante. Rentrée = abri frais type garage (5-10 °C).
 * waterShare = part du volume du pot à apporter par arrosage.
 */
enum class Place(val label: String, val emoji: String, val waterShare: Double) {
    INSIDE("Rentrée", "🏠", 0.15),
    OUTSIDE("Dehors", "🌳", 0.25)
}

/** Commune française (geo.api.gouv.fr). */
data class Commune(val name: String, val code: String, val postal: String, val lat: Double, val lon: Double) {
    /** Clé de cache météo : ~1 km de précision suffit. */
    val key: String get() = String.format(Locale.US, "%.2f_%.2f", lat, lon)

    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name); put("code", code); put("postal", postal); put("lat", lat); put("lon", lon)
    }

    companion object {
        fun fromJson(o: JSONObject?): Commune? = try {
            if (o == null) null else Commune(
                o.getString("name"), o.optString("code"), o.optString("postal"),
                o.getDouble("lat"), o.getDouble("lon")
            )
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * Repères pour un pot moyen (M) :
 * warmDays = intervalle en pièce chauffée, coolDays = intervalle au frais (5-10 °C),
 * minTemp = température en dessous de laquelle la plante souffre,
 * dry = plante grasse ou en repos sec → moitié moins d'eau par arrosage.
 */
data class Species(
    val id: String,
    val name: String,
    val emoji: String,
    val warmDays: Int,
    val coolDays: Int,
    val minTemp: Int,
    val dry: Boolean,
    val tip: String
) {
    fun days(place: Place): Int = if (place == Place.INSIDE) coolDays else warmDays
}

object Catalog {
    val all: List<Species> = listOf(
        Species("agrumes", "Agrumes (oranger, kumquat…)", "🍊", 7, 12, 3, false, "Main légère : humidifier la motte sans la détremper. On augmente fin février."),
        Species("aloe", "Aloe vera", "🌵", 21, 30, 5, true, "Très peu en hiver : le substrat doit sécher complètement."),
        Species("anthurium", "Anthurium", "❤️", 7, 10, 15, false, "Garder légèrement humide, jamais détrempé."),
        Species("areca", "Areca", "🌴", 7, 10, 15, false, "Aime l'humidité ambiante : brumiser les feuilles."),
        Species("aromatiques", "Aromatiques (basilic, persil…)", "🌱", 4, 7, 8, false, "Petits pots : sèchent vite près d'un radiateur."),
        Species("begonia", "Bégonia", "🌸", 7, 10, 12, false, "Arroser au pied, sans mouiller les feuilles."),
        Species("bougainvillier", "Bougainvillier (hivernage)", "🌺", 10, 15, 5, false, "Repos hivernal au frais : deux arrosages par mois suffisent."),
        Species("cactus", "Cactus", "🌵", 21, 30, 5, true, "Repos hivernal : environ une fois par mois, voire moins au froid."),
        Species("calathea", "Calathea", "🍃", 6, 9, 16, false, "Eau non calcaire, terreau toujours frais."),
        Species("chlorophytum", "Chlorophytum (plante araignée)", "🕷️", 7, 12, 8, false, "Tolère bien un oubli."),
        Species("citronnier", "Citronnier", "🍋", 7, 12, 3, false, "Main légère, environ une fois par semaine au-dessus de 12 °C, moins au froid. Pas d'eau dans la soucoupe."),
        Species("croton", "Croton", "🍂", 6, 9, 15, false, "Craint le sec et les courants d'air."),
        Species("mandevilla", "Dipladénia / Mandevilla", "🌺", 10, 15, 8, false, "Repos au frais, arrosage réduit."),
        Species("dracaena", "Dracaena", "🌿", 10, 15, 13, false, "Laisser sécher la moitié du pot."),
        Species("ficus_benjamina", "Ficus benjamina", "🌳", 7, 11, 13, false, "Perd ses feuilles si trop d'eau ou s'il est déplacé."),
        Species("ficus_elastica", "Ficus elastica (caoutchouc)", "🌳", 9, 14, 10, false, "Laisser sécher les 3 premiers cm."),
        Species("ficus_lyrata", "Ficus lyrata", "🌳", 9, 14, 13, false, "Arrosage copieux mais espacé."),
        Species("fougere", "Fougère", "🌿", 4, 7, 10, false, "Ne jamais laisser sécher complètement."),
        Species("fuchsia", "Fuchsia (hivernage)", "🌸", 14, 21, 3, false, "Au frais et à peine humide en hiver."),
        Species("geranium", "Géranium / pélargonium (hivernage)", "🌺", 14, 30, 3, true, "Environ une fois par mois au frais, très légèrement. Reprendre en février-mars."),
        Species("geranium_citronnelle", "Géranium citronnelle (hivernage)", "🌿", 10, 21, 3, true, "Un peu moins sec qu'un géranium classique s'il garde ses feuilles."),
        Species("gerbera", "Gerbera", "🌼", 6, 10, 8, false, "Terreau frais mais pas détrempé. Arroser au bord du pot, pas sur le cœur."),
        Species("griffe_sorciere", "Griffe de sorcière (hivernage)", "🌵", 21, 30, 0, true, "Plante grasse : presque au sec tout l'hiver, hors gel."),
        Species("kentia", "Kentia", "🌴", 7, 12, 10, false, "Garder frais mais bien drainé."),
        Species("laurier_rose", "Laurier-rose (hivernage)", "🌸", 10, 15, 0, false, "Hors gel, peu d'eau en hiver."),
        Species("lavande", "Lavande (hivernage)", "💜", 14, 21, 0, true, "Craint l'excès d'eau : très peu en hiver."),
        Species("monstera", "Monstera", "🌿", 7, 11, 12, false, "Laisser sécher les 3 premiers cm entre deux arrosages."),
        Species("oiseau_paradis", "Oiseau de paradis (Strelitzia)", "🦜", 9, 14, 5, false, "Laisser sécher le dessus du pot. Il craint l'eau stagnante."),
        Species("olivier", "Olivier (hivernage)", "🫒", 14, 21, 0, false, "Peu d'eau en hiver, jamais de soucoupe pleine."),
        Species("orchidee", "Orchidée (Phalaenopsis)", "🌸", 7, 10, 15, false, "Tremper le pot 10 min puis bien égoutter."),
        Species("peperomia", "Peperomia", "🍀", 10, 15, 12, true, "Feuilles charnues : supporte le sec."),
        Species("petunia", "Pétunia (hivernage)", "🌸", 10, 15, 5, false, "Rabattu et au frais : garder à peine humide."),
        Species("philodendron", "Philodendron", "🌿", 7, 11, 13, false, "Laisser sécher en surface."),
        Species("pilea", "Pilea", "🪙", 7, 11, 10, false, "Arroser quand le terreau est sec sur 2 cm."),
        Species("succulentes", "Plantes grasses", "🪴", 14, 21, 5, true, "Arrosage léger, seulement quand le substrat est totalement sec."),
        Species("pothos", "Pothos", "🍃", 7, 11, 12, false, "Les feuilles qui tombent signalent la soif."),
        Species("sansevieria", "Sansevieria", "🗡️", 21, 35, 10, true, "Ultra résistante : l'excès d'eau est son seul ennemi."),
        Species("schefflera", "Schefflera", "🌿", 9, 14, 10, false, "Laisser sécher entre deux arrosages."),
        Species("spathiphyllum", "Spathiphyllum", "🤍", 5, 8, 15, false, "Il s'affaisse quand il a soif, puis se redresse vite."),
        Species("verveine_citron", "Verveine citronnelle (hivernage)", "🍋", 14, 21, 0, true, "Elle perd ses feuilles en hiver, c'est normal. Juste éviter que la motte sèche complètement."),
        Species("yucca", "Yucca", "🌴", 14, 21, 5, true, "Très peu d'eau en hiver."),
        Species("zamioculcas", "Zamioculcas", "🌿", 21, 30, 12, true, "Ses rhizomes stockent l'eau : arrosage rare."),
        Species("autre", "Autre plante", "🪴", 7, 12, 5, false, "Arroser quand le terreau est sec sur 2-3 cm.")
    )

    fun byId(id: String): Species = all.firstOrNull { it.id == id } ?: all.last()
}

fun computedInterval(species: Species, pot: PotSize, place: Place): Int =
    max(2, (species.days(place) * pot.factor).roundToInt())

/** Volume estimé par arrosage, en ml. */
fun estimatedMl(species: Species, pot: PotSize, place: Place): Int {
    val ml = pot.litres * 1000 * place.waterShare * (if (species.dry) 0.5 else 1.0)
    return if (ml < 1000) max(50, (ml / 50).roundToInt() * 50) else (ml / 250).roundToInt() * 250
}

fun formatMl(ml: Int): String =
    if (ml < 1000) "≈ $ml ml" else "≈ " + String.format(Locale.FRENCH, "%.2f", ml / 1000.0).trimEnd('0').trimEnd(',') + " L"

/** Vrai si la plante risque de souffrir du froid à cet endroit (garage 5-10 °C). */
fun tooCold(species: Species, place: Place): Boolean = place == Place.INSIDE && species.minTemp > 5

data class Plant(
    val id: String,
    val name: String,
    val speciesId: String,
    val pot: PotSize,
    val place: Place,
    val commune: Commune?,     // null = commune par défaut des réglages
    val customDays: Int?,      // intervalle forcé à la main (null = calculé)
    val photoPath: String?,
    val lastWatered: Long,     // epoch ms
    val snoozeUntil: Long?,    // rappel reporté jusqu'à (epoch ms)
    val outdoor: OutdoorPlan? = null  // calculé au chargement (dehors + météo), jamais sauvegardé
) {
    val species: Species get() = Catalog.byId(speciesId)
    val intervalDays: Int get() = customDays ?: computedInterval(species, pot, place)
    val waterMl: Int get() = outdoor?.waterMl ?: estimatedMl(species, pot, place)

    /** Vrai si l'arrosage dehors est calculé d'après la météo (sinon : intervalle fixe). */
    val weatherBased: Boolean get() = place == Place.OUTSIDE && outdoor != null

    fun communeOrDefault(ctx: Context): Commune? = commune ?: Prefs.defaultCommune(ctx)

    fun lastWateredDate(): LocalDate =
        Instant.ofEpochMilli(lastWatered).atZone(ZoneId.systemDefault()).toLocalDate()

    fun nextDueDate(): LocalDate {
        val o = outdoor
        return if (place == Place.OUTSIDE && o != null) o.dueDate ?: o.horizonEnd.plusDays(1)
        else lastWateredDate().plusDays(intervalDays.toLong())
    }

    fun daysLeft(today: LocalDate = LocalDate.now()): Long =
        ChronoUnit.DAYS.between(today, nextDueDate())

    fun isDue(today: LocalDate = LocalDate.now()): Boolean = daysLeft(today) <= 0

    /** 1 = vient d'être arrosée, 0 = à arroser. */
    fun waterLevel(today: LocalDate = LocalDate.now()): Float {
        val o = outdoor
        if (place == Place.OUTSIDE && o != null) {
            return (1f - o.deficitMl.toFloat() / o.triggerMl.toFloat()).coerceIn(0f, 1f)
        }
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
            (0 until arr.length()).map { withOutdoor(ctx, fromJson(arr.getJSONObject(it))) }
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
            save(ctx, transform(load(ctx)))
            load(ctx)  // relu pour recalculer les plans d'arrosage dehors
        }

    /** Plantes dehors : bilan hydrique d'après la météo en cache de leur commune. */
    private fun withOutdoor(ctx: Context, p: Plant): Plant {
        if (p.place != Place.OUTSIDE) return p
        val f = p.communeOrDefault(ctx)?.let { WeatherRepo.cached(ctx, it) }
        return p.copy(outdoor = f?.let { OutdoorModel.plan(p, it) })
    }

    private fun toJson(p: Plant): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("species", p.speciesId)
        put("pot", p.pot.name)
        put("place", p.place.name)
        p.commune?.let { put("commune", it.toJson()) }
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
        // anciennes versions : COOL / WARM = rentrée
        place = if (o.optString("place") == "OUTSIDE") Place.OUTSIDE else Place.INSIDE,
        commune = Commune.fromJson(o.optJSONObject("commune")),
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

    fun defaultCommune(ctx: Context): Commune? =
        sp(ctx).getString("commune", null)?.let { runCatching { Commune.fromJson(JSONObject(it)) }.getOrNull() }

    fun setDefaultCommune(ctx: Context, c: Commune) {
        sp(ctx).edit().putString("commune", c.toJson().toString()).apply()
    }

    /** Dernier jour (epochDay) où on a signalé « peut ressortir » pour cette plante. */
    fun outNotifiedDay(ctx: Context, plantId: String): Long = sp(ctx).getLong("out_$plantId", 0L)
    fun setOutNotifiedDay(ctx: Context, plantId: String, day: Long) {
        sp(ctx).edit().putLong("out_$plantId", day).apply()
    }
}
