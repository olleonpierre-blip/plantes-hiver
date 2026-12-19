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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.ImeAction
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
import kotlin.math.roundToInt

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

data class AppState(
    val plants: List<Plant>,
    val forecasts: Map<String, Forecast>,
    val defaultCommune: Commune?,
    val weatherLoading: Boolean
) {
    fun forecastFor(commune: Commune?): Forecast? = (commune ?: defaultCommune)?.let { forecasts[it.key] }
}

class AppActions(
    val onSave: (Plant) -> Unit,
    val onDelete: (Plant) -> Unit,
    val onWater: (Plant) -> Unit,
    val onRestore: (Plant) -> Unit,
    val onMove: (Plant, Place) -> Unit,
    val onSettingsChanged: () -> Unit,
    val onDefaultCommune: (Commune) -> Unit,
    val onRefreshWeather: () -> Unit
)

@Composable
fun App(state: AppState, actions: AppActions) {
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
            state = state,
            actions = actions,
            onAdd = { screen = Screen.Edit(null) },
            onOpen = { screen = Screen.Edit(it) },
            onSettings = { screen = Screen.Options }
        )
        is Screen.Edit -> EditScreen(
            original = s.plant,
            state = state,
            onBack = { screen = Screen.Home },
            onSave = { actions.onSave(it); screen = Screen.Home },
            onDelete = { actions.onDelete(it); screen = Screen.Home }
        )
        is Screen.Options -> {
            BackHandler { screen = Screen.Home }
            SettingsScreen(state = state, actions = actions, onBack = { screen = Screen.Home })
        }
    }
}

// ---------- Accueil ----------

@Composable
private fun HomeScreen(
    state: AppState,
    actions: AppActions,
    onAdd: () -> Unit,
    onOpen: (Plant) -> Unit,
    onSettings: () -> Unit
) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showCommune by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val plants = state.plants
    val advices = plants.associate { it.id to Advisor.advise(it, state.forecastFor(it.commune), today) }

    val cold = plants.filter { advices[it.id]?.level == AdviceLevel.DANGER }
    val due = plants.filter { it.isDue(today) && it !in cold }.sortedBy { it.daysLeft(today) }
    val later = plants.filter { it.place == Place.INSIDE && !it.isDue(today) }.sortedBy { it.daysLeft(today) }
    val outside = plants.filter { it.place == Place.OUTSIDE && !it.isDue(today) && it !in cold }
        .sortedBy { it.daysLeft(today) }

    fun undoable(p: Plant, message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(message = message, actionLabel = "Annuler", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) actions.onRestore(p)
        }
    }
    val water: (Plant) -> Unit = { p ->
        actions.onWater(p)
        if (p.place == Place.OUTSIDE && p.weatherBased) {
            undoable(p, "${p.name} arrosée. Prochaine fois : selon la météo")
        } else {
            val next = LocalDate.now().plusDays(p.intervalDays.toLong())
            undoable(p, "${p.name} arrosée. Prochaine fois : ${next.format(dateFr)}")
        }
    }
    val move: (Plant, Place) -> Unit = { p, pl ->
        actions.onMove(p, pl)
        undoable(p, if (pl == Place.INSIDE) "${p.name} rentrée 🏠" else "${p.name} sortie 🌳")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("💧 À boire !", fontWeight = FontWeight.Bold)
                        Text(
                            "…crient tes plantes, été comme hiver",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic
                        )
                    }
                },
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
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = pad.calculateTopPadding() + 12.dp,
                bottom = pad.calculateBottomPadding() + 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { WeatherBanner(state, onPick = { showCommune = true }) }
            if (plants.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("🪴", fontSize = 72.sp)
                        Spacer(Modifier.height(16.dp))
                        Text("Aucune plante pour l'instant", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Ajoute tes plantes : je te rappelle l'arrosage et je surveille le froid pour celles qui sont dehors.",
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (cold.isNotEmpty()) {
                item { SectionTitle("🥶 À rentrer (${cold.size})") }
                items(cold, key = { it.id }) { PlantCard(it, advices[it.id], today, onOpen, water, move) }
            }
            if (due.isNotEmpty()) {
                item { SectionTitle("💧 À arroser (${due.size})") }
                items(due, key = { it.id }) { PlantCard(it, advices[it.id], today, onOpen, water, move) }
            }
            if (later.isNotEmpty()) {
                item { SectionTitle("🏠 Rentrées") }
                items(later, key = { it.id }) { PlantCard(it, advices[it.id], today, onOpen, water, move) }
            }
            if (outside.isNotEmpty()) {
                item { SectionTitle("🌳 Dehors") }
                items(outside, key = { it.id }) { PlantCard(it, advices[it.id], today, onOpen, water, move) }
            }
        }
    }

    if (showCommune) {
        CommuneDialog(
            onDismiss = { showCommune = false },
            onPick = { actions.onDefaultCommune(it); showCommune = false }
        )
    }
}

@Composable
private fun WeatherBanner(state: AppState, onPick: () -> Unit) {
    val c = state.defaultCommune
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (c == null) {
                Text("📍 Choisis ta commune pour activer les alertes météo", fontWeight = FontWeight.SemiBold)
                Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Text("Choisir ma commune") }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("📍 ${c.name}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (state.weatherLoading) {
                        Text("actualisation…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                val days = state.forecastFor(null)?.fromToday()?.take(7).orEmpty()
                if (days.isEmpty()) {
                    Text("Météo pas encore disponible", style = MaterialTheme.typography.bodySmall)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        days.forEach { DayBox(it, Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private val dayShort: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.FRENCH)
private val dayShortDate: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)

@Composable
private fun DayBox(d: DayWeather, modifier: Modifier) {
    val min = d.tmin
    val frost = min != null && min <= 0.0
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (frost) Color(0xFFBBDEFB) else Color.White)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(d.date.format(dayShort).removeSuffix("."), fontSize = 11.sp)
        Text(
            if (min == null) "–" else "${min.roundToInt()}°",
            fontWeight = FontWeight.Bold,
            color = if (frost) Color(0xFF0D47A1) else Color.Unspecified
        )
        Text(d.tmax?.let { "${it.roundToInt()}°" } ?: "–", fontSize = 11.sp, color = Color(0xFFBF360C))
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
private fun AdviceLine(advice: Advice?) {
    if (advice == null) return
    val (emoji, color) = when (advice.level) {
        AdviceLevel.DANGER -> "🥶" to Late
        AdviceLevel.WATCH -> "⚠️" to Today
        AdviceLevel.OK -> "✅" to Green
        AdviceLevel.GO_OUT -> "🌱" to Green
        AdviceLevel.STAY_IN -> "🏠" to Color(0xFF616161)
        AdviceLevel.UNKNOWN -> "☁️" to Color(0xFF9E9E9E)
    }
    Text(
        "$emoji ${advice.text}",
        color = color,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (advice.level == AdviceLevel.DANGER) FontWeight.Bold else FontWeight.Normal
    )
}

@Composable
private fun PlantCard(
    p: Plant,
    advice: Advice?,
    today: LocalDate,
    onOpen: (Plant) -> Unit,
    onWater: (Plant) -> Unit,
    onMove: (Plant, Place) -> Unit
) {
    val d = p.daysLeft(today)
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
                    "${p.place.emoji} ${p.species.name} · pot ${p.pot.label} · ${formatMl(p.waterMl)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                run {
                    val status: String
                    val color: Color
                    val o = p.outdoor
                    when {
                        p.place == Place.OUTSIDE && o != null && o.dueDate == null -> {
                            status = "💧 Rien avant ${o.horizonEnd.format(dayShortDate)}"; color = Green
                        }
                        d < 0 -> { status = "💧 En retard de ${-d} j"; color = Late }
                        d == 0L -> { status = "💧 Aujourd'hui"; color = Today }
                        d == 1L -> { status = "💧 Demain"; color = Green }
                        else -> { status = "💧 Dans $d jours"; color = Green }
                    }
                    val suffix = when {
                        p.weatherBased -> " · météo"
                        p.place == Place.OUTSIDE -> " · sans météo"
                        else -> ""
                    }
                    Text(status + suffix, color = color, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { p.waterLevel(today) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = Water,
                        trackColor = Color(0xFFE3F2FD)
                    )
                    Spacer(Modifier.height(4.dp))
                }
                AdviceLine(advice)
            }
            Spacer(Modifier.width(10.dp))
            when {
                p.place == Place.OUTSIDE && advice?.level == AdviceLevel.DANGER -> {
                    Button(
                        onClick = { onMove(p, Place.INSIDE) },
                        colors = ButtonDefaults.buttonColors(containerColor = Late),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) { Text("🏠 Rentrer") }
                }
                advice?.level == AdviceLevel.GO_OUT && d > 0 -> {
                    Button(
                        onClick = { onMove(p, Place.OUTSIDE) },
                        colors = ButtonDefaults.buttonColors(containerColor = Green),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) { Text("🌳 Sortir") }
                }
                d <= 0 -> {
                    Button(
                        onClick = { onWater(p) },
                        colors = ButtonDefaults.buttonColors(containerColor = Water),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) { Text("💧 Arrosée") }
                }
                else -> {
                    OutlinedButton(
                        onClick = { onWater(p) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) { Text("💧") }
                }
            }
        }
    }
}

@Composable
private fun CommuneDialog(onDismiss: () -> Unit, onPick: (Commune) -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Commune>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun search() {
        if (query.trim().length < 2 || loading) return
        loading = true
        error = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { GeoApi.search(query) } }
            loading = false
            r.onSuccess {
                results = it
                if (it.isEmpty()) error = "Aucune commune trouvée"
            }.onFailure {
                error = "Recherche impossible : vérifie la connexion"
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
        title = { Text("Choisir la commune") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Nom ou code postal") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() })
                )
                Button(onClick = { search() }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                    Text(if (loading) "Recherche…" else "🔍 Rechercher")
                }
                val err = error
                if (err != null) Text(err, color = Late)
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    results.forEach { c ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(c) }
                                .padding(vertical = 10.dp)
                        ) {
                            Text(c.name, fontWeight = FontWeight.SemiBold)
                            Text(c.postal, style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    )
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
    state: AppState,
    onBack: () -> Unit,
    onSave: (Plant) -> Unit,
    onDelete: (Plant) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(original?.name ?: "") }
    var speciesId by remember { mutableStateOf(original?.speciesId ?: "autre") }
    var pot by remember { mutableStateOf(original?.pot ?: PotSize.M) }
    var place by remember { mutableStateOf(original?.place ?: Place.INSIDE) }
    var commune by remember { mutableStateOf(original?.commune) }
    var showCommune by remember { mutableStateOf(false) }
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

            // Emplacement
            Label("Emplacement")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Place.values().forEach { pl ->
                    val content: @Composable () -> Unit = {
                        Text("${pl.emoji} ${pl.label}", fontWeight = FontWeight.Bold)
                    }
                    if (pl == place) {
                        Button(
                            onClick = { place = pl; if (custom) customDays = computedInterval(species, pot, pl) },
                            modifier = Modifier.weight(1f)
                        ) { content() }
                    } else {
                        OutlinedButton(
                            onClick = { place = pl; if (custom) customDays = computedInterval(species, pot, pl) },
                            modifier = Modifier.weight(1f)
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

            // Commune et météo
            val effective = commune ?: state.defaultCommune
            Label("Commune (météo)")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (effective == null) "Aucune commune choisie"
                    else "📍 ${effective.name}" + if (commune == null) " (par défaut)" else "",
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { showCommune = true }) { Text("Changer") }
            }
            if (commune != null && state.defaultCommune != null) {
                TextButton(onClick = { commune = null }) { Text("Revenir à la commune par défaut") }
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF1F8E9)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "🌡️ Supporte jusqu'à ${species.minTemp} °C · alerte sous ${Advisor.deg(Advisor.threshold(species))}",
                        fontWeight = FontWeight.SemiBold
                    )
                    val forecast = state.forecastFor(commune)
                    if (effective != null && forecast == null) {
                        Text("Météo chargée après l'enregistrement.", style = MaterialTheme.typography.bodySmall)
                    } else if (effective != null) {
                        val preview = Plant(
                            id = "", name = name, speciesId = speciesId, pot = pot, place = place,
                            commune = commune, customDays = null, photoPath = null,
                            lastWatered = System.currentTimeMillis(), snoozeUntil = null
                        )
                        AdviceLine(Advisor.advise(preview, forecast))
                    }
                }
            }

            // Fréquence
            if (place == Place.OUTSIDE) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val previewOut = Plant(
                        id = "", name = name, speciesId = speciesId, pot = pot, place = Place.OUTSIDE,
                        commune = commune, customDays = null, photoPath = null,
                        lastWatered = System.currentTimeMillis() - daysAgo * 86_400_000L, snoozeUntil = null
                    )
                    val plan = state.forecastFor(commune)?.let { OutdoorModel.plan(previewOut, it) }
                    val reserve = (pot.litres * 1000 * OutdoorModel.SOIL_SHARE).roundToInt()
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("🌞 Terrasse au soleil, pluie comprise", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Calcul quotidien d'après la pluie et l'évaporation de la commune. Réserve du pot ≈ $reserve ml : " +
                                "arrosage quand la moitié est consommée.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        val due = plan?.dueDate
                        when {
                            plan == null -> Text(
                                "Sans météo pour l'instant : un arrosage tous les ${computedInterval(species, pot, Place.OUTSIDE)} j par défaut.",
                                fontWeight = FontWeight.SemiBold
                            )
                            due == null -> Text(
                                "Aucun arrosage nécessaire d'ici le ${plan.horizonEnd.format(dateFr)}",
                                fontWeight = FontWeight.SemiBold
                            )
                            else -> Text(
                                "Prochain arrosage estimé : ${due.format(dateFr)} (${formatMl(plan.waterMl)})",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            } else Card(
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
            if (place == Place.INSIDE) Text(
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
                            commune = commune,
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
                                    "≈ tous les ${s.coolDays} j rentrée (pot M) · supporte ${s.minTemp} °C",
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

    if (showCommune) {
        CommuneDialog(
            onDismiss = { showCommune = false },
            onPick = { commune = it; showCommune = false }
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
private fun SettingsScreen(state: AppState, actions: AppActions, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val plants = state.plants
    val onChanged = actions.onSettingsChanged
    var showCommune by remember { mutableStateOf(false) }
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

            Label("Commune par défaut (météo)")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(state.defaultCommune?.let { "📍 ${it.name}" } ?: "Aucune", modifier = Modifier.weight(1f))
                TextButton(onClick = { showCommune = true }) {
                    Text(if (state.defaultCommune == null) "Choisir" else "Changer")
                }
            }
            OutlinedButton(
                onClick = {
                    actions.onRefreshWeather()
                    Toast.makeText(ctx, "Vérification lancée", Toast.LENGTH_SHORT).show()
                },
                enabled = state.defaultCommune != null && !state.weatherLoading,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (state.weatherLoading) "Vérification…" else "🌦️ Vérifier la météo maintenant") }
            Text(
                "Vérification automatique chaque soir vers ${Meteo.CHECK_HOUR} h. Alerte si une plante dehors risque " +
                    "moins que sa température limite + ${Advisor.MARGIN.roundToInt()} °C dans les ${Advisor.ALERT_DAYS} jours. " +
                    "« Peut ressortir » de mars à juin si rien de tel sur ${Advisor.OUT_DAYS} jours. " +
                    "Prévisions : Open-Meteo. Communes : geo.api.gouv.fr.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            Button(onClick = { testNotification(ctx, plants) }, modifier = Modifier.fillMaxWidth()) {
                Text("🔔 Envoyer une notification de test")
            }

            Label("Rappels fiables sur Samsung")
            Text(
                "Pour que Samsung n'endorme pas l'appli : Paramètres › Applications › À boire ! › Batterie › « Non restreinte ».",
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

    SettingsCommuneDialog(
        show = showCommune,
        onDismiss = { showCommune = false },
        onPick = { actions.onDefaultCommune(it); showCommune = false }
    )
}

@Composable
private fun SettingsCommuneDialog(show: Boolean, onDismiss: () -> Unit, onPick: (Commune) -> Unit) {
    if (show) CommuneDialog(onDismiss = onDismiss, onPick = onPick)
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
