package fr.plantes.hiver

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf

class MainActivity : ComponentActivity() {

    private val plants = mutableStateOf<List<Plant>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Reminders.ensureChannel(this)
        handleIntent(intent)
        reload()
        setContent {
            PlantesTheme {
                App(
                    plants = plants.value,
                    onSave = ::savePlant,
                    onDelete = ::deletePlant,
                    onWater = ::waterPlant,
                    onRestore = ::restorePlant,
                    onSettingsChanged = { Reminders.reschedule(this) }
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
        // Les données ont pu changer via la notification (report)
        reload()
        Reminders.reschedule(this)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(Reminders.EXTRA_FROM_NOTIF, false) == true) {
            Reminders.cancelNotification(this)
        }
    }

    private fun reload() {
        plants.value = PlantStore.load(this)
    }

    private fun afterChange() {
        Reminders.reschedule(this)
        reload()
    }

    private fun savePlant(p: Plant) {
        val old = PlantStore.load(this).firstOrNull { it.id == p.id }
        if (old != null && old.photoPath != p.photoPath) Photos.delete(old.photoPath)
        PlantStore.update(this) { list ->
            if (list.any { it.id == p.id }) list.map { if (it.id == p.id) p else it } else list + p
        }
        afterChange()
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

    /** Annulation : remet la plante dans son état d'avant l'arrosage. */
    private fun restorePlant(p: Plant) {
        PlantStore.update(this) { list -> list.map { if (it.id == p.id) p else it } }
        afterChange()
    }
}
