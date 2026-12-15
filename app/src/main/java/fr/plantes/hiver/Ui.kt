@file:OptIn(ExperimentalMaterial3Api::class)

package fr.plantes.hiver

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

// ---------- Thème ----------

private val Green = Color(0xFF2E7D32)
private val Water = Color(0xFF1E88E5)
private val Late = Color(0xFFC62828)
private val Today = Color(0xFFEF6C00)

@Composable
fun PlantesTheme(content: @Composable () -> Unit) {
    val scheme = lightColorScheme(
        primary = Green,
        onPrimary = Color.White,
        primaryContainer = Color(0xFFC8E6C9),
        onPrimaryContainer = Color(0xFF0B3D0E),
        secondary = Water,
        background = Color(0xFFF5F9F4),
        surface = Color(0xFFF5F9F4)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

private val dateFr: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)

// ---------- Navigation ----------

private sealed interface Screen {
    object Home : Screen
    data class Edit(val plant: Plant?) : Screen
    object Options : Screen
}

@Composable
fun App(
    plants: List<Plant>,
    onSave: (Plant) -> Unit,
    onDelete: (Plant) -> Unit,
    onWater: (Plant) -> Unit,
    onRestore: (Plant) -> Unit,
    onSettingsChanged: () -> Unit
) {
    val ctx = LocalContext.current
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    when (val s = screen) {
        is Screen.Home -> HomeScreen(
            plants = plants,
            onAdd = { screen = Screen.Edit(null) },
            onOpen = { screen = Screen.Edit(it) },
            onSettings = { screen = Screen.Options },
            onWater = onWater,
            onRestore = onRestore
        )
        is Screen.Edit -> EditScreen(
            original = s.plant,
            onBack = { screen = Screen.Home },
            onSave = { onSave(it); screen = Screen.Home },
            onDelete = { onDelete(it); screen = Screen.Home }
        )
        is Screen.Options -> {
            BackHandler { screen = Screen.Home }
            SettingsScreen(
                plants = plants,
                onBack = { screen = Screen.Home },
                onChanged = onSettingsChanged
            )
        }
    }
}

// ---------- Accueil ----------

@Composable
private fun HomeScreen(
    plants: List<Plant>,
    onAdd: () -> Unit,
    onOpen: (Plant) -> Unit,
    onSettings: () -> Unit,
    onWater: (Plant) -> Unit,
    onRestore: (Plant) -> Unit
) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val due = plants.filter { it.isDue(today) }.sortedBy { it.daysLeft(today) }
    val later = plants.filterNot { it.isDue(today) }.sortedBy { it.daysLeft(today) }

    val water: (Plant) -> Unit = { p ->
        onWater(p)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val next = LocalDate.now().plusDays(p.intervalDays.toLong())
            val r = snackbar.showSnackbar(
                message = "${p.name} arrosée. Prochaine fois : ${next.format(dateFr)}",
                actionLabel = "Annuler",
                duration = SnackbarDuration.Short
            )
            if (r == SnackbarResult.ActionPerformed) onRestore(p)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("🪴 Mes plantes d'hiver", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Réglages") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Ajouter") }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { pad ->
        if (plants.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(pad).padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("🪴", fontSize = 72.sp)
                Spacer(Modifier.height(16.dp))
                Text("Aucune plante pour l'instant", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Ajoute les plantes que tu as rentrées pour l'hiver : je te préviendrai quand elles auront soif.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = pad.calculateTopPadding() + 12.dp,
                    bottom = pad.calculateBottomPadding() + 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (due.isNotEmpty()) {
                    item { SectionTitle("💧 À arroser (${due.size})") }
                    items(due, key = { it.id }) { PlantCard(it, today, onOpen, water) }
                }
                if (later.isNotEmpty()) {
                    item { SectionTitle("😌 Plus tard") }
                    items(later, key = { it.id }) { PlantCard(it, today, onOpen, water) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun PlantCard(p: Plant, today: LocalDate, onOpen: (Plant) -> Unit, onWater: (Plant) -> Unit) {
    val d = p.daysLeft(today)
    val status: String
    val color: Color
    when {
        d < 0 -> { status = "En retard de ${-d} j"; color = Late }
        d == 0L -> { status = "Aujourd'hui"; color = Today }
        d == 1L -> { status = "Demain"; color = Green }
        else -> { status = "Dans $d jours"; color = Green }
    }
    Card(
        onClick = { onOpen(p) },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            PlantThumb(p.photoPath, p.species.emoji, 84.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    p.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${p.species.name} · pot ${p.pot.label} · ${formatMl(p.waterMl)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(status, color = color, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { p.waterLevel(today) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = Water,
                    trackColor = Color(0xFFE3F2FD)
                )
            }
            Spacer(Modifier.width(10.dp))
            if (d <= 0) {
                Button(
                    onClick = { onWater(p) },
                    colors = ButtonDefaults.buttonColors(containerColor = Water),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) { Text("💧 Arrosée") }
            } else {
                OutlinedButton(
                    onClick = { onWater(p) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) { Text("💧") }
            }
        }
    }
}

@Composable
private fun rememberPhoto(path: String?, size: Int): ImageBitmap? {
    val state = produceState<ImageBitmap?>(initialValue = null, path, size) {
        value = if (path == null) null else withContext(Dispatchers.IO) {
            Photos.decode(path, size)?.asImageBitmap()
        }
    }
    return state.value
}

@Composable
private fun PlantThumb(path: String?, emoji: String, size: Dp, modifier: Modifier = Modifier.size(size)) {
    val img = rememberPhoto(path, 400)
    Box(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFFE8F5E9)),
        contentAlignment = Alignment.Center
    ) {
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(emoji, fontSize = (size.value * 0.45f).sp)
        }
    }
}

// ---------- Ajout / modification ----------

@Composable
private fun EditScreen(
    original: Plant?,
    onBack: () -> Unit,
    onSave: (Plant) -> Unit,
    onDelete: (Plant) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(original?.name ?: "") }
    var speciesId by remember { mutableStateOf(original?.speciesId ?: "autre") }
    var pot by remember { mutableStateOf(original?.pot ?: PotSize.M) }
    var place by remember { mutableStateOf(original?.place ?: Place.COOL) }
    var custom by remember { mutableStateOf(original?.customDays != null) }
    var customDays by remember { mutableStateOf(original?.intervalDays ?: 10) }
    var photo by remember { mutableStateOf(original?.photoPath) }
    val originalDaysAgo = remember {
        original?.let { ChronoUnit.DAYS.between(it.lastWateredDate(), LocalDate.now()).toInt().coerceAtLeast(0) } ?: 0
    }
    var daysAgo by remember { mutableStateOf(originalDaysAgo) }
    var showSpecies by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val species = Catalog.byId(speciesId)
    val computed = computedInterval(species, pot, place)
    val waterMl = estimatedMl(species, pot, place)
    val interval = if (custom) customDays else computed
    val nextDate = LocalDate.now().minusDays(daysAgo.toLong()).plusDays(interval.toLong())

    // Quitter sans enregistrer : on supprime la photo prise entre-temps
    val cancel = {
        if (photo != original?.photoPath) Photos.delete(photo)
        onBack()
    }
    BackHandler { cancel() }

    val cameraFile = remember { File(ctx.cacheDir, "camera.jpg") }
    val cameraUri: Uri = remember { FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", cameraFile) }

    fun usePhoto(uri: Uri) {
        scope.launch {
            val path = withContext(Dispatchers.IO) { Photos.importFrom(ctx, uri) }
            if (path == null) {
                Toast.makeText(ctx, "Impossible de lire cette photo", Toast.LENGTH_SHORT).show()
            } else {
                val previous = photo
                if (previous != null && previous != original?.photoPath) Photos.delete(previous)
                photo = path
            }
        }
    }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) usePhoto(cameraUri)
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) usePhoto(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (original == null) "Nouvelle plante" else "Modifier") },
                navigationIcon = {
                    IconButton(onClick = { cancel() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            )
        }
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Photo
            PlantThumb(photo, species.emoji, 220.dp, Modifier.fillMaxWidth().height(220.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { takePicture.launch(cameraUri) }, modifier = Modifier.weight(1f)) {
                    Text("📷 Photo")
                }
                OutlinedButton(
                    onClick = {
                        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("🖼️ Galerie") }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nom (ex. Monstera du salon)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Espèce
            Label("Espèce")
            OutlinedButton(onClick = { showSpecies = true }, modifier = Modifier.fillMaxWidth()) {
                Text("${species.emoji}  ${species.name}", modifier = Modifier.weight(1f))
                Text("▾")
            }
            Text(
                "💡 ${species.tip}",
                style = MaterialTheme.typography.bodySmall,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Pot
            Label("Taille du pot (diamètre)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PotSize.values().forEach { size ->
                    val selected = size == pot
                    val content: @Composable () -> Unit = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(size.label, fontWeight = FontWeight.Bold)
                            Text(size.detail, fontSize = 10.sp, maxLines = 1)
                        }
                    }
                    if (selected) {
                        Button(
                            onClick = { pot = size },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(4.dp)
                        ) { content() }
                    } else {
                        OutlinedButton(
                            onClick = { pot = size },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(4.dp)
                        ) { content() }
                    }
                }
            }

            // Lieu d'hivernage
            Label("Où passe-t-elle l'hiver ?")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Place.values().forEach { pl ->
                    val content: @Composable () -> Unit = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(pl.label, fontWeight = FontWeight.Bold, fontSize = 13.sp, textAlign = TextAlign.Center)
                            Text(pl.detail, fontSize = 11.sp)
                        }
                    }
                    if (pl == place) {
                        Button(
                            onClick = { place = pl; if (custom) customDays = computedInterval(species, pot, pl) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(6.dp)
                        ) { content() }
                    } else {
                        OutlinedButton(
                            onClick = { place = pl; if (custom) customDays = computedInterval(species, pot, pl) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(6.dp)
                        ) { content() }
                    }
                }
            }
            if (tooCold(species, place)) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "⚠️ ${species.name} souffre en dessous de ${species.minTemp} °C. Un garage à 5-10 °C risque de l'abîmer : une pièce chauffée serait plus sûre.",
                        color = Late,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Fréquence
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "💧 Arrosage tous les $interval jours",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Environ ${formatMl(waterMl).removePrefix("≈ ")} par arrosage",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        "Volume estimé d'après la taille du pot. Arrête dès que l'eau ressort par le dessous et vide la soucoupe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (custom) "Réglé à la main" else "Calculé (espèce, pot, lieu)",
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = custom,
                            onCheckedChange = {
                                custom = it
                                if (it) customDays = computed
                            }
                        )
                    }
                    if (custom) {
                        Stepper(customDays, 1..90, 1, "$customDays j") { customDays = it }
                    }
                }
            }

            // Dernier arrosage
            Label("Dernier arrosage")
            Stepper(daysAgo, 0..90, 1, whenLabel(daysAgo)) { daysAgo = it }
            Text(
                "Prochain arrosage : ${nextDate.format(dateFr)}",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )

            Button(
                onClick = {
                    val wateringChanged = original == null || daysAgo != originalDaysAgo
                    val lastWatered = if (wateringChanged) {
                        System.currentTimeMillis() - daysAgo * 86_400_000L
                    } else {
                        original!!.lastWatered
                    }
                    onSave(
                        Plant(
                            id = original?.id ?: UUID.randomUUID().toString(),
                            name = name.trim().ifEmpty { species.name },
                            speciesId = speciesId,
                            pot = pot,
                            place = place,
                            customDays = if (custom) customDays else null,
                            photoPath = photo,
                            lastWatered = lastWatered,
                            snoozeUntil = if (wateringChanged) null else original?.snoozeUntil
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text("Enregistrer", fontWeight = FontWeight.Bold) }

            if (original != null) {
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Supprimer cette plante", color = Late)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showSpecies) {
        AlertDialog(
            onDismissRequest = { showSpecies = false },
            confirmButton = { TextButton(onClick = { showSpecies = false }) { Text("Fermer") } },
            title = { Text("Choisir l'espèce") },
            text = {
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    Catalog.all.forEach { s ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    speciesId = s.id
                                    if (custom) customDays = computedInterval(s, pot, place)
                                    showSpecies = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.emoji, fontSize = 24.sp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(s.name, fontWeight = if (s.id == speciesId) FontWeight.Bold else FontWeight.Normal)
                                Text(
                                    "≈ tous les ${s.days(place)} j (pot M, ${place.label.lowercase()})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        )
    }

    if (confirmDelete && original != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer ${original.name} ?") },
            text = { Text("La plante et sa photo seront effacées.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    if (photo != original.photoPath) Photos.delete(photo)
                    onDelete(original)
                }) { Text("Supprimer", color = Late) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } }
        )
    }
}

private fun whenLabel(daysAgo: Int): String = when (daysAgo) {
    0 -> "Aujourd'hui"
    1 -> "Hier"
    else -> "Il y a $daysAgo jours"
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Stepper(value: Int, range: IntRange, step: Int, label: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { onChange((value - step).coerceIn(range)) },
            enabled = value > range.first
        ) { Text("−", fontSize = 20.sp) }
        Text(
            label,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium
        )
        OutlinedButton(
            onClick = { onChange((value + step).coerceIn(range)) },
            enabled = value < range.last
        ) { Text("+", fontSize = 20.sp) }
    }
}

// ---------- Réglages ----------

@Composable
private fun SettingsScreen(plants: List<Plant>, onBack: () -> Unit, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    var hour by remember { mutableStateOf(Prefs.hour(ctx)) }
    var minute by remember { mutableStateOf(Prefs.minute(ctx)) }

    fun saveTime(h: Int, m: Int) {
        hour = h
        minute = m
        Prefs.setTime(ctx, h, m)
        onChanged()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Réglages") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            )
        }
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Label("Heure des rappels")
            Text(
                String.format(Locale.FRENCH, "%02d:%02d", hour, minute),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            Stepper(hour, 0..23, 1, "Heure") { saveTime(it, minute) }
            Stepper(minute, 0..45, 15, "Minutes") { saveTime(hour, it) }
            Text(
                "« Demain matin » reporte aussi à cette heure-là.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            Button(onClick = { testNotification(ctx, plants) }, modifier = Modifier.fillMaxWidth()) {
                Text("🔔 Envoyer une notification de test")
            }

            Label("Rappels fiables sur Samsung")
            Text(
                "Pour que Samsung n'endorme pas l'appli : Paramètres › Applications › Plantes d'hiver › Batterie › « Non restreinte ».",
                style = MaterialTheme.typography.bodyMedium
            )
            OutlinedButton(
                onClick = {
                    val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(i)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Ouvrir les réglages de l'appli") }

            HorizontalDivider()

            Text(
                "Fréquences et volumes sont des repères recoupés avec Truffaut, Jardiner Malin, Futura, consoGlobe et le Jardin botanique de Montréal. Aucune source ne donne de règle universelle : vérifie au doigt et reporte si le terreau est encore humide à 2-3 cm.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun testNotification(ctx: Context, plants: List<Plant>) {
    if (plants.isEmpty()) {
        Toast.makeText(ctx, "Ajoute d'abord une plante", Toast.LENGTH_SHORT).show()
        return
    }
    if (!Reminders.notificationsAllowed(ctx)) {
        Toast.makeText(ctx, "Notifications désactivées : autorise-les dans les réglages de l'appli", Toast.LENGTH_LONG).show()
        return
    }
    val due = plants.filter { it.isDue() }
    Reminders.notify(ctx, due.ifEmpty { plants.take(3) })
}
