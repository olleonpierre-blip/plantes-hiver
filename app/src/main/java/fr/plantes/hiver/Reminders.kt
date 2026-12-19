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
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max

/**
 * Logique des rappels :
 * - une seule alarme système, programmée sur le prochain rappel (toutes plantes confondues) ;
 * - à l'heure dite, une notification regroupe toutes les plantes à arroser ;
 * - sans réaction, on relance le lendemain à l'heure des rappels ;
 * - « Dans 3 h » / « Demain matin » reportent les plantes de la notification.
 */
object Reminders {
    const val CHANNEL_ID = "arrosage"
    const val NOTIF_ID = 1001
    const val ACTION_ALARM = "fr.plantes.hiver.ALARM"
    const val ACTION_SNOOZE_3H = "fr.plantes.hiver.SNOOZE_3H"
    const val ACTION_SNOOZE_TOMORROW = "fr.plantes.hiver.SNOOZE_TOMORROW"
    const val EXTRA_IDS = "ids"
    const val EXTRA_FROM_NOTIF = "from_notif"

    private const val PI_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(CHANNEL_ID, "Rappels d'arrosage", NotificationManager.IMPORTANCE_HIGH)
            ch.description = "Te prévient quand une plante a besoin d'eau"
            nm.createNotificationChannel(ch)
        }
    }

    fun atReminderTime(ctx: Context, date: LocalDate): Long =
        date.atTime(Prefs.hour(ctx), Prefs.minute(ctx))
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun tomorrowMorning(ctx: Context): Long = atReminderTime(ctx, LocalDate.now().plusDays(1))

    fun fireTime(ctx: Context, p: Plant): Long = p.snoozeUntil ?: atReminderTime(ctx, p.nextDueDate())

    private fun alarmIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java).setAction(ACTION_ALARM)
        return PendingIntent.getBroadcast(ctx, 0, i, PI_FLAGS)
    }

    fun reschedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(ctx)
        am.cancel(pi)
        val plants = PlantStore.load(ctx)
        if (plants.isEmpty()) return
        val next = plants.minOf { fireTime(ctx, it) }
        val at = max(next, System.currentTimeMillis() + 5_000L)
        // Alarme « inexacte » : peut glisser de quelques minutes, sans permission spéciale
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun onAlarm(ctx: Context) {
        val now = System.currentTimeMillis()
        // isDue() : une plante dehors dont la pluie a entre-temps rempli le pot n'est plus signalée
        val due = PlantStore.load(ctx).filter { fireTime(ctx, it) <= now + 60_000L && it.isDue() }
        if (due.isNotEmpty()) {
            notify(ctx, due)
            val ids = due.map { it.id }.toSet()
            val again = tomorrowMorning(ctx)
            PlantStore.update(ctx) { list ->
                list.map { if (it.id in ids) it.copy(snoozeUntil = again) else it }
            }
        }
        reschedule(ctx)
    }

    fun snooze(ctx: Context, ids: Collection<String>, until: Long) {
        PlantStore.update(ctx) { list ->
            list.map { if (it.id in ids && it.isDue()) it.copy(snoozeUntil = until) else it }
        }
        cancelNotification(ctx)
        reschedule(ctx)
    }

    fun cancelNotification(ctx: Context) {
        NotificationManagerCompat.from(ctx).cancel(NOTIF_ID)
    }

    fun notificationsAllowed(ctx: Context): Boolean =
        NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    fun notify(ctx: Context, plants: List<Plant>) {
        if (plants.isEmpty()) return
        ensureChannel(ctx)
        if (!notificationsAllowed(ctx)) return

        val lines = plants.map { "${it.species.emoji} ${it.name} · ${formatMl(it.waterMl)}" }
        val title = if (plants.size == 1) "💧 ${plants[0].name} réclame à boire !" else "🍻 Tournée générale : ${plants.size} plantes ont soif"
        val ids = plants.map { it.id }.toTypedArray()

        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FROM_NOTIF, true)
        }
        val openPi = PendingIntent.getActivity(ctx, 10, open, PI_FLAGS)

        val snooze3h = Intent(ctx, ActionReceiver::class.java)
            .setAction(ACTION_SNOOZE_3H).putExtra(EXTRA_IDS, ids)
        val snoozeTomorrow = Intent(ctx, ActionReceiver::class.java)
            .setAction(ACTION_SNOOZE_TOMORROW).putExtra(EXTRA_IDS, ids)

        val builder = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(title)
            .setContentText(lines.joinToString(", "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .addAction(0, "J'y vais", openPi)
            .addAction(0, "Dans 3 h", PendingIntent.getBroadcast(ctx, 11, snooze3h, PI_FLAGS))
            .addAction(0, "Demain matin", PendingIntent.getBroadcast(ctx, 12, snoozeTomorrow, PI_FLAGS))

        plants.firstNotNullOfOrNull { it.photoPath }
            ?.let { Photos.decode(it, 256) }
            ?.let { builder.setLargeIcon(it) }

        try {
            NotificationManagerCompat.from(ctx).notify(NOTIF_ID, builder.build())
        } catch (e: SecurityException) {
            // permission retirée entre-temps : on ignore
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.onAlarm(context)
    }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ids = intent.getStringArrayExtra(Reminders.EXTRA_IDS)?.toList() ?: return
        val until = when (intent.action) {
            Reminders.ACTION_SNOOZE_3H -> System.currentTimeMillis() + 3 * 3_600_000L
            Reminders.ACTION_SNOOZE_TOMORROW -> Reminders.tomorrowMorning(context)
            else -> return
        }
        Reminders.snooze(context, ids, until)
    }
}

/** Reprogramme l'alarme après un redémarrage, une mise à jour ou un changement d'heure. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.reschedule(context)
        Meteo.scheduleAlarm(context)
    }
}
