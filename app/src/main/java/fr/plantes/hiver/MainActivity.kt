package fr.plantes.hiver

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val plants = mutableStateOf<List<Plant>>(emptyList())
    private val forecasts = mutableStateOf<Map<String, Forecast>>(emptyMap())
    private val defaultCommune = mutableStateOf<Commune?>(null)
    private val weatherLoading = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Reminders.ensureChannel(this)
        Meteo.ensureChannel(this)
        handleIntent(intent)
        reload()
        setContent {
            PlantesTheme {
                App(
                    state = AppState(
                        plants = plants.value,
                        forecasts = forecasts.value,
                        defaultCommune = defaultCommune.value,
                        weatherLoading = weatherLoading.value
                    ),
                    actions = AppActions(
                        onSave = ::savePlant,
                        onDelete = ::deletePlant,
                        onWater = ::waterPlant,
                        onRestore = ::restorePlant,
                        onMove = ::movePlant,
                        onSettingsChanged = { Reminders.reschedule(this) },
                        onDefaultCommune = ::setDefaultCommune,
                        onRefreshWeather = { refreshWeather(force = true, check = true) }
                    )
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Les données ont pu changer via une notification (report, etc.)
        reload()
        Reminders.reschedule(this)
        Meteo.scheduleAlarm(this)
        refreshWeather(force = false, check = false)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(Reminders.EXTRA_FROM_NOTIF, false) == true) {
            Reminders.cancelNotification(this)
        }
    }

    private fun reload() {
        plants.value = PlantStore.load(this)
        defaultCommune.value = Prefs.defaultCommune(this)
    }

    /** Cache d'abord (instantané), puis réseau. check = envoyer aussi les alertes. */
    private fun refreshWeather(force: Boolean, check: Boolean) {
        val ctx = this
        lifecycleScope.launch {
            forecasts.value = withContext(Dispatchers.IO) { Meteo.loadAll(ctx, network = false) }
            weatherLoading.value = true
            val map = withContext(Dispatchers.IO) {
                if (check) Meteo.runCheck(ctx)
                Meteo.loadAll(ctx, network = true, force = force && !check)
            }
            forecasts.value = map
            reload()                      // recalcule l'arrosage des plantes dehors
            Reminders.reschedule(ctx)
            val ok = map.isNotEmpty()
            weatherLoading.value = false
            if (force && !ok && defaultCommune.value != null) {
                Toast.makeText(ctx, "Météo injoignable : vérifie la connexion", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun afterChange() {
        Reminders.reschedule(this)
        reload()
    }

    private fun setDefaultCommune(c: Commune) {
        Prefs.setDefaultCommune(this, c)
        reload()
        refreshWeather(force = true, check = false)
    }

    private fun savePlant(p: Plant) {
        val old = PlantStore.load(this).firstOrNull { it.id == p.id }
        if (old != null && old.photoPath != p.photoPath) Photos.delete(old.photoPath)
        PlantStore.update(this) { list ->
            if (list.any { it.id == p.id }) list.map { if (it.id == p.id) p else it } else list + p
        }
        afterChange()
        if (p.commune != null && p.commune.key !in forecasts.value) refreshWeather(force = false, check = false)
    }

    private fun deletePlant(p: Plant) {
        Photos.delete(p.photoPath)
        PlantStore.update(this) { list -> list.filterNot { it.id == p.id } }
        afterChange()
    }

    private fun waterPlant(p: Plant) {
        val now = System.currentTimeMillis()
        val updated = PlantStore.update(this) { list ->
            list.map { if (it.id == p.id) it.copy(lastWatered = now, snoozeUntil = null) else it }
        }
        if (updated.none { it.isDue() }) Reminders.cancelNotification(this)
        afterChange()
    }

    /** Rentrer / sortir une plante. En rentrant, on repart d'un arrosage « aujourd'hui ». */
    private fun movePlant(p: Plant, place: Place) {
        PlantStore.update(this) { list ->
            list.map {
                if (it.id != p.id) it
                else if (place == Place.INSIDE) it.copy(place = place, lastWatered = System.currentTimeMillis(), snoozeUntil = null)
                else it.copy(place = place, snoozeUntil = null)
            }
        }
        afterChange()
    }

    /** Annulation : remet la plante dans son état précédent. */
    private fun restorePlant(p: Plant) {
        PlantStore.update(this) { list -> list.map { if (it.id == p.id) p else it } }
        afterChange()
    }
}
