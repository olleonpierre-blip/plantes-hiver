package fr.plantes.hiver

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

// ---------- Réseau ----------

private fun httpGet(url: String): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 10_000
    conn.readTimeout = 15_000
    conn.setRequestProperty("User-Agent", "PlantesHiver/1.0 (Android, usage personnel)")
    try {
        val code = conn.responseCode
        if (code != 200) throw IOException("HTTP $code")
        return conn.inputStream.bufferedReader().use { it.readText() }
    } finally {
        conn.disconnect()
    }
}

/** Recherche de communes via l'API officielle geo.api.gouv.fr (nom ou code postal). */
object GeoApi {
    fun search(query: String): List<Commune> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val param = if (q.matches(Regex("\\d{5}"))) "codePostal=$q"
        else "nom=" + URLEncoder.encode(q, "UTF-8")
        val url = "https://geo.api.gouv.fr/communes?$param" +
            "&fields=nom,code,codesPostaux,centre,departement&boost=population&limit=15"
        val arr = JSONArray(httpGet(url))
        val out = mutableListOf<Commune>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val coords = o.optJSONObject("centre")?.optJSONArray("coordinates") ?: continue
            val dept = o.optJSONObject("departement")?.optString("code") ?: ""
            val postal = o.optJSONArray("codesPostaux")?.optString(0) ?: ""
            out += Commune(
                name = o.getString("nom") + if (dept.isNotEmpty()) " ($dept)" else "",
                code = o.optString("code"),
                postal = postal,
                lat = coords.getDouble(1),
                lon = coords.getDouble(0)
            )
        }
        return out
    }
}

// ---------- Prévisions ----------

data class DayWeather(
    val date: LocalDate,
    val tmin: Double?,
    val tmax: Double?,
    val rain: Double?,   // mm
    val et0: Double?     // évapotranspiration de référence, mm (pour l'arrosage dehors)
)

data class Forecast(val fetchedAt: Long, val days: List<DayWeather>) {
    fun fromToday(today: LocalDate = LocalDate.now()) = days.filter { !it.date.isBefore(today) }
    fun past(today: LocalDate = LocalDate.now()) = days.filter { it.date.isBefore(today) }
}

/** Open-Meteo : 30 jours passés + 16 jours de prévision, mis en cache par commune. */
object WeatherRepo {
    private const val FRESH_MS = 3 * 3_600_000L

    private fun file(ctx: Context, c: Commune) = File(ctx.filesDir, "meteo_${c.key}.json")

    fun cached(ctx: Context, c: Commune): Forecast? = try {
        val f = file(ctx, c)
        if (!f.exists()) null else {
            val o = JSONObject(f.readText())
            parse(o.getLong("fetchedAt"), o.getString("raw"))
        }
    } catch (e: Exception) {
        null
    }

    /** Renvoie la prévision (réseau si le cache a plus de 3 h, sinon cache). Jamais d'exception. */
    fun get(ctx: Context, c: Commune, network: Boolean = true, force: Boolean = false): Forecast? {
        val cache = cached(ctx, c)
        val now = System.currentTimeMillis()
        if (!network || (!force && cache != null && now - cache.fetchedAt < FRESH_MS)) return cache
        return try {
            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                    "&daily=temperature_2m_min,temperature_2m_max,precipitation_sum,et0_fao_evapotranspiration" +
                    "&past_days=30&forecast_days=16&timezone=Europe%%2FParis",
                c.lat, c.lon
            )
            val raw = httpGet(url)
            val parsed = parse(now, raw)
            file(ctx, c).writeText(JSONObject().put("fetchedAt", now).put("raw", raw).toString())
            parsed
        } catch (e: Exception) {
            cache
        }
    }

    private fun parse(fetchedAt: Long, raw: String): Forecast {
        val daily = JSONObject(raw).getJSONObject("daily")
        val time = daily.getJSONArray("time")
        fun col(name: String): JSONArray? = daily.optJSONArray(name)
        val tmin = col("temperature_2m_min")
        val tmax = col("temperature_2m_max")
        val rain = col("precipitation_sum")
        val et0 = col("et0_fao_evapotranspiration")
        fun JSONArray?.at(i: Int): Double? =
            if (this == null || i >= length() || isNull(i)) null else optDouble(i).takeIf { !it.isNaN() }
        val days = (0 until time.length()).map { i ->
            DayWeather(LocalDate.parse(time.getString(i)), tmin.at(i), tmax.at(i), rain.at(i), et0.at(i))
        }
        return Forecast(fetchedAt, days)
    }
}

// ---------- Conseils ----------

enum class AdviceLevel { DANGER, WATCH, OK, GO_OUT, STAY_IN, UNKNOWN }

data class Advice(val level: AdviceLevel, val text: String)

object Advisor {
    const val MARGIN = 2.0      // marge : il fait plus froid au ras du pot qu'à 2 m
    const val ALERT_DAYS = 3    // alerte « à rentrer » si froid dans les 3 prochains jours
    const val OUT_DAYS = 15     // « peut ressortir » si aucun froid sur 15 jours
    private val SPRING = 3..6   // on ne propose de ressortir que de mars à juin
    const val HEAT = 32.0       // forte chaleur (°C)

    fun threshold(s: Species): Double = s.minTemp + MARGIN

    fun deg(t: Double): String = "${t.roundToInt()} °C"

    fun dayLabel(d: LocalDate, today: LocalDate = LocalDate.now()): String =
        when (ChronoUnit.DAYS.between(today, d)) {
            0L -> "aujourd'hui"
            1L -> "demain"
            else -> d.format(DateTimeFormatter.ofPattern("EEEE d", Locale.FRENCH))
        }

    fun advise(p: Plant, f: Forecast?, today: LocalDate = LocalDate.now()): Advice {
        val next = f?.fromToday(today).orEmpty().filter { it.tmin != null }
        if (next.isEmpty()) return Advice(AdviceLevel.UNKNOWN, "Météo indisponible")
        val th = threshold(p.species)

        return if (p.place == Place.OUTSIDE) {
            val soon = next.take(ALERT_DAYS).filter { it.tmin!! < th }.minByOrNull { it.tmin!! }
            val later = next.firstOrNull { it.tmin!! < th }
            when {
                soon != null -> Advice(
                    AdviceLevel.DANGER,
                    "À rentrer : ${deg(soon.tmin!!)} prévu ${dayLabel(soon.date, today)}"
                )
                later != null -> Advice(
                    AdviceLevel.WATCH,
                    "Froid possible ${dayLabel(later.date, today)} (${deg(later.tmin!!)})"
                )
                else -> {
                    val hot = next.take(ALERT_DAYS).firstOrNull { (it.tmax ?: 0.0) >= HEAT }
                    if (hot != null) Advice(
                        AdviceLevel.WATCH,
                        "Forte chaleur ${dayLabel(hot.date, today)} (${deg(hot.tmax!!)}) : arrosage le matin"
                    )
                    else Advice(AdviceLevel.OK, "Peut rester dehors (min ${deg(next.minOf { it.tmin!! })} sur 16 j)")
                }
            }
        } else {
            val window = next.take(OUT_DAYS)
            val coldest = window.minByOrNull { it.tmin!! }!!
            when {
                today.monthValue !in SPRING ->
                    Advice(AdviceLevel.STAY_IN, "À l'abri jusqu'au printemps")
                window.size >= OUT_DAYS - 1 && coldest.tmin!! >= th ->
                    Advice(AdviceLevel.GO_OUT, "Peut ressortir : pas moins de ${deg(coldest.tmin!!)} sur 15 j")
                else -> Advice(
                    AdviceLevel.STAY_IN,
                    "Encore trop tôt : ${deg(coldest.tmin!!)} prévu ${dayLabel(coldest.date, today)}"
                )
            }
        }
    }
}

// ---------- Vérification du soir + alertes ----------

object Meteo {
    private const val CHANNEL_ID = "meteo"
    private const val NOTIF_COLD = 2001
    private const val NOTIF_OUT = 2002
    private const val WORK = "meteo-check"
    const val CHECK_HOUR = 18

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "Alertes météo", NotificationManager.IMPORTANCE_HIGH)
            ch.description = "Froid annoncé pour une plante dehors, ou printemps propice pour ressortir"
            nm.createNotificationChannel(ch)
        }
    }

    /** Toutes les communes utiles (défaut + exceptions). */
    fun communes(ctx: Context, plants: List<Plant>): List<Commune> =
        (listOfNotNull(Prefs.defaultCommune(ctx)) + plants.mapNotNull { it.commune }).distinctBy { it.key }

    fun loadAll(ctx: Context, network: Boolean, force: Boolean = false): Map<String, Forecast> {
        val plants = PlantStore.load(ctx)
        val out = mutableMapOf<String, Forecast>()
        for (c in communes(ctx, plants)) {
            WeatherRepo.get(ctx, c, network, force)?.let { out[c.key] = it }
        }
        return out
    }

    /** Alarme quotidienne à 18 h qui déclenche la vérification (avec réseau via WorkManager). */
    fun scheduleAlarm(ctx: Context) {
        val now = LocalDateTime.now()
        var at = now.toLocalDate().atTime(CHECK_HOUR, 0)
        if (!at.isAfter(now)) at = at.plusDays(1)
        val ms = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(
            ctx, 1, Intent(ctx, MeteoAlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        ctx.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, pi)
    }

    fun enqueueCheck(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<MeteoWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req)
    }

    /**
     * Télécharge la météo et envoie les alertes.
     * Renvoie false si aucune prévision n'a pu être obtenue.
     */
    fun runCheck(ctx: Context): Boolean {
        val plants = PlantStore.load(ctx)
        if (Prefs.defaultCommune(ctx) == null && plants.none { it.commune != null }) return true
        val forecasts = loadAll(ctx, network = true, force = true)
        if (forecasts.isEmpty()) return false

        val today = LocalDate.now()
        fun adviceOf(p: Plant) = Advisor.advise(p, p.communeOrDefault(ctx)?.let { forecasts[it.key] }, today)

        val cold = plants.filter { it.place == Place.OUTSIDE }
            .map { it to adviceOf(it) }
            .filter { it.second.level == AdviceLevel.DANGER }
        if (cold.isNotEmpty()) {
            val title = if (today.monthValue in 3..6) "🥶 Gelée tardive annoncée" else "🥶 Plantes à rentrer"
            notify(ctx, NOTIF_COLD, title, cold.map { (p, a) -> "${p.species.emoji} ${p.name} : ${a.text.removePrefix("À rentrer : ")}" })
        } else {
            NotificationManagerCompat.from(ctx).cancel(NOTIF_COLD)
        }

        // « Peut ressortir » : au plus une fois par semaine et par plante
        val out = plants.filter { it.place == Place.INSIDE }
            .filter { adviceOf(it).level == AdviceLevel.GO_OUT }
            .filter { today.toEpochDay() - Prefs.outNotifiedDay(ctx, it.id) >= 7 }
        if (out.isNotEmpty()) {
            notify(ctx, NOTIF_OUT, "🌱 Elles peuvent ressortir", out.map { "${it.species.emoji} ${it.name}" })
            out.forEach { Prefs.setOutNotifiedDay(ctx, it.id, today.toEpochDay()) }
        }
        Reminders.reschedule(ctx)  // les dates d'arrosage dehors ont pu bouger
        return true
    }

    private fun notify(ctx: Context, id: Int, title: String, lines: List<String>) {
        ensureChannel(ctx)
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            ctx, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(lines.joinToString(", "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (e: SecurityException) {
            // permission retirée
        }
    }
}

class MeteoAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Meteo.enqueueCheck(context)
        Meteo.scheduleAlarm(context)
    }
}

class MeteoWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ok = withContext(Dispatchers.IO) { Meteo.runCheck(applicationContext) }
        return if (ok || runAttemptCount >= 4) Result.success() else Result.retry()
    }
}

// ---------- Arrosage dehors : bilan hydrique ----------

/**
 * dueDate = jour où le pot aura consommé la moitié de sa réserve (null = pas sur l'horizon).
 * deficitMl = eau manquante à la fin d'hier ; waterMl = eau à apporter le jour J.
 */
data class OutdoorPlan(
    val dueDate: LocalDate?,
    val waterMl: Int,
    val deficitMl: Int,
    val triggerMl: Int,
    val reserveMl: Int,
    val horizonEnd: LocalDate
)

/**
 * Pot = réservoir. Chaque jour : déficit += évaporation − pluie, borné entre 0 et la réserve.
 * Hypothèses : terrasse en plein soleil, pluie reçue, terreau standard.
 * Voir docs/arrosage-dehors.md.
 */
object OutdoorModel {
    const val SOIL_SHARE = 0.25  // réserve utile = 25 % du volume du pot
    const val TRIGGER = 0.5      // on arrose quand la moitié est consommée
    const val FOLIAGE = 1.5      // la plante déborde du pot
    const val TERRACE = 1.2      // chaleur renvoyée par la terrasse et les murs
    const val RAIN_EFF = 0.7     // part de la pluie qui arrive dans le pot

    fun potArea(p: PotSize): Double = when (p) {
        PotSize.S -> 0.008
        PotSize.M -> 0.02
        PotSize.L -> 0.05
        PotSize.XL -> 0.1
    }

    fun kc(s: Species): Double = if (s.dry) 0.5 else 0.8

    /** Perte en ml pour une ET0 donnée (mm). */
    fun lossMl(p: Plant, et0: Double): Double = et0 * kc(p.species) * potArea(p.pot) * FOLIAGE * TERRACE * 1000

    fun plan(p: Plant, f: Forecast, today: LocalDate = LocalDate.now()): OutdoorPlan? {
        val start = p.lastWateredDate()
        val days = f.days.filter { !it.date.isBefore(start) }.sortedBy { it.date }
        if (days.isEmpty()) return null
        val reserve = p.pot.litres * 1000 * SOIL_SHARE
        val trigger = reserve * TRIGGER
        val area = potArea(p.pot)

        var deficit = 0.0
        var deficitNow = 0.0
        var due: LocalDate? = null
        var dueMl = 0.0
        for (d in days) {
            val loss = lossMl(p, d.et0 ?: 0.0)
            val rain = (d.rain ?: 0.0) * area * RAIN_EFF * 1000
            deficit = (deficit + loss - rain).coerceIn(0.0, reserve)
            if (d.date.isBefore(today)) deficitNow = deficit
            if (due == null && deficit >= trigger) {
                due = d.date
                dueMl = deficit
            }
        }
        fun round50(x: Double) = (Math.round(x / 50.0) * 50).toInt().coerceAtLeast(50)
        return OutdoorPlan(
            dueDate = due,
            waterMl = round50(if (due != null) dueMl else trigger),
            deficitMl = deficitNow.toInt(),
            triggerMl = trigger.toInt(),
            reserveMl = reserve.toInt(),
            horizonEnd = days.last().date
        )
    }
}
