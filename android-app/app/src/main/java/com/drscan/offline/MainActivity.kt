package com.drscan.offline

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.Date
import kotlin.math.max

private val ClinicalGreen = Color(0xFF006948)
private val ClinicalMint = Color(0xFF97F5CC)
private val GradeNames = listOf("No DR", "Mild", "Moderate", "Severe", "Proliferative")
private const val PREFS = "drscan_preferences"
private const val THEME_KEY = "theme_mode"

class MainActivity : ComponentActivity() {
    private lateinit var inference: DrScanInference
    private lateinit var db: ScanDatabase

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inference = DrScanInference(this)
        db = ScanDatabase.get(this)
        setContent {
            val context = LocalContext.current
            val preferences = remember { context.getSharedPreferences(PREFS, MODE_PRIVATE) }
            var themeMode by remember { mutableStateOf(preferences.getString(THEME_KEY, "system") ?: "system") }
            var showWelcome by remember { mutableStateOf(!preferences.getBoolean("welcome_seen", false)) }
            val dark = when (themeMode) {
                "dark" -> true
                "light" -> false
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            DrScanTheme(dark) {
                DrScanApp(
                    model = inference,
                    db = db,
                    themeMode = themeMode,
                    showWelcome = showWelcome,
                    onWelcomeDone = {
                        preferences.edit().putBoolean("welcome_seen", true).apply()
                        showWelcome = false
                    },
                    onThemeChange = { mode ->
                        themeMode = mode
                        preferences.edit().putString(THEME_KEY, mode).apply()
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        if (::inference.isInitialized) inference.close()
        super.onDestroy()
    }
}

@Composable
private fun DrScanTheme(dark: Boolean, content: @Composable () -> Unit) {
    val colors = if (dark) darkColorScheme(
        primary = Color(0xFF68DBA9), onPrimary = Color(0xFF003824),
        secondary = Color(0xFF97F5CC), onSecondary = Color(0xFF003824),
        background = Color(0xFF0B1712), onBackground = Color(0xFFEAF1EC),
        surface = Color(0xFF12211B), onSurface = Color(0xFFEAF1EC),
        surfaceVariant = Color(0xFF20342B), onSurfaceVariant = Color(0xFFC0D0C7),
        outline = Color(0xFF81958A), error = Color(0xFFFFB4AB),
    ) else lightColorScheme(
        primary = ClinicalGreen, onPrimary = Color.White,
        secondary = Color(0xFF006C4E), onSecondary = Color.White,
        background = Color(0xFFF8F9FF), onBackground = Color(0xFF121C2A),
        surface = Color.White, onSurface = Color(0xFF121C2A),
        surfaceVariant = Color(0xFFEFF4FF), onSurfaceVariant = Color(0xFF3D4A42),
        outline = Color(0xFF6D7A72), error = Color(0xFFBA1A1A),
    )
    MaterialTheme(colorScheme = colors, content = content)
}

private enum class Page(val label: String) { Home("Home"), History("History"), Settings("Settings") }
private data class ResultState(val image: Bitmap, val prediction: Prediction)
private data class AndroidBenchmarkReport(
    val inference: TimingSummary,
    val fullFlow: TimingSummary,
    val phoneModel: String,
    val androidVersion: String,
    val apkSizeMb: Double,
)

@Composable
private fun DrScanApp(
    model: DrScanInference,
    db: ScanDatabase,
    themeMode: String,
    showWelcome: Boolean,
    onWelcomeDone: () -> Unit,
    onThemeChange: (String) -> Unit,
) {
    val context = LocalContext.current
    if (showWelcome) {
        AndroidLandingPage(onContinue = onWelcomeDone)
        return
    }
    val scope = rememberCoroutineScope()
    val scans by db.scans().observeAll().collectAsStateWithLifecycle(initialValue = emptyList())
    var page by remember { mutableStateOf(Page.Home) }
    var selectedScan by remember { mutableStateOf<ScanEntity?>(null) }
    var patientId by remember { mutableStateOf("") }
    var patientName by remember { mutableStateOf("") }
    var ageText by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<ResultState?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var showBenchmark by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            busy = true
            error = null
            val id = patientId.trim()
            val name = patientName.trim()
            val age = ageText.toIntOrNull()?.takeIf { it in 0..120 }
            scope.launch {
                try {
                    val (original, prediction) = withContext(Dispatchers.IO) {
                        val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                            ?: error("Could not open image")
                        bitmap to model.predict(bitmap)
                    }
                    val now = System.currentTimeMillis()
                    val directory = File(context.filesDir, "scans").apply { mkdirs() }
                    val originalFile = File(directory, "${now}_original.jpg")
                    val heatFile = File(directory, "${now}_heatmap.jpg")
                    val (recommendation, explanation) = recommendation(prediction.grade)
                    withContext(Dispatchers.IO) {
                        FileOutputStream(originalFile).use { original.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                        FileOutputStream(heatFile).use { prediction.heatmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                        val probabilities = JSONArray().also { array -> prediction.probabilities.forEach { array.put(it.toDouble()) } }.toString()
                        db.scans().insert(
                            ScanEntity(
                                patientId = id,
                                patientName = name,
                                age = age,
                                timestamp = now,
                                grade = prediction.grade,
                                confidence = prediction.confidence,
                                probabilities = probabilities,
                                referable = prediction.grade >= 2,
                                recommendation = recommendation,
                                explanation = explanation,
                                quality = prediction.quality,
                                qualityReason = prediction.qualityReason,
                                originalPath = originalFile.absolutePath,
                                heatmapPath = heatFile.absolutePath,
                            ),
                        )
                    }
                    result = ResultState(original, prediction)
                } catch (failure: Throwable) {
                    error = failure.message ?: "Prediction failed"
                } finally {
                    busy = false
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp) {
                Page.entries.forEach { item ->
                    val icon = when (item) {
                        Page.Home -> Icons.Filled.Home
                        Page.History -> Icons.Filled.History
                        Page.Settings -> Icons.Filled.Settings
                    }
                    NavigationBarItem(
                        selected = page == item && selectedScan == null,
                        onClick = { page = item; selectedScan = null; result = null; showBenchmark = false },
                        icon = { Icon(icon, contentDescription = item.label) },
                        label = {
                            if (item == Page.Settings) {
                                Text(item.label, Modifier.pointerInput(Unit) {
                                    detectTapGestures(onLongPress = {
                                        page = Page.Settings
                                        selectedScan = null
                                        showBenchmark = true
                                    })
                                })
                            } else Text(item.label)
                        },
                    )
                }
            }
        },
    ) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets),
        ) {
            AppHeader()
            when (page) {
                Page.Home -> {
                    val currentResult = result
                    if (currentResult == null) {
                        HomeView(
                            patientId, { patientId = it }, patientName, { patientName = it }, ageText, { ageText = it },
                            busy, error, onChoose = { picker.launch("image/*") },
                        )
                    } else {
                        ResultView(currentResult, onNew = { result = null; patientId = ""; patientName = ""; ageText = "" })
                    }
                }
                Page.History -> {
                    val selected = selectedScan
                    if (selected == null) HistoryView(scans, onClear = { confirmClearHistory = true }) { selectedScan = it }
                    else ScanDetailView(selected) { selectedScan = null }
                }
                Page.Settings -> if (showBenchmark) BenchmarkView(model) { showBenchmark = false }
                    else SettingsView(themeMode, onThemeChange)
            }
        }
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("Clear scan history?") },
            text = { Text("This permanently removes all saved scans and their images from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearHistory = false
                    scope.launch(Dispatchers.IO) {
                        db.scans().deleteAll()
                        File(context.filesDir, "scans").deleteRecursively()
                    }
                }) { Text("Clear history", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClearHistory = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AndroidLandingPage(onContinue: () -> Unit) {
    val motion = rememberInfiniteTransition(label = "landing-eye")
    val scale by motion.animateFloat(
        initialValue = 1f, targetValue = 1.035f,
        animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eye-breath",
    )
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(17.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.drscan_icon), contentDescription = "DRScan app icon", modifier = Modifier.size(43.dp), contentScale = ContentScale.Fit)
            Column(Modifier.padding(start = 11.dp)) {
                Text("DRScan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("RETINAL SCREENING SUPPORT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                Text("OFFLINE", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(26.dp))
                .background(Color(0xFF03130F)).border(1.dp, ClinicalMint.copy(alpha = .3f), RoundedCornerShape(26.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painterResource(R.drawable.landing_retina_eye),
                contentDescription = "Illustrated eye representing retinal screening",
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale },
                contentScale = ContentScale.Fit,
            )
            Box(Modifier.size(230.dp).border(1.dp, ClinicalMint.copy(alpha = .22f), CircleShape))
            Box(Modifier.size(185.dp).border(1.dp, ClinicalMint.copy(alpha = .15f), CircleShape))
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                Text("ON-DEVICE AI · PRIVATE BY DESIGN", Modifier.padding(horizontal = 12.dp, vertical = 7.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            Text("A clearer view of retinal health", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Review a fundus image with a five-grade screening estimate, image-quality feedback, and an AI focus map—all processed on this phone.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(onClick = onContinue, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
            Text("Open DRScan", fontWeight = FontWeight.SemiBold)
            Icon(Icons.Filled.ChevronRight, null, modifier = Modifier.padding(start = 7.dp))
        }
        DisclaimerCard()
    }
}

@Composable
private fun AppHeader() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.drscan_icon), contentDescription = "DRScan app icon", modifier = Modifier.size(44.dp), contentScale = ContentScale.Fit)
        Column(Modifier.padding(start = 11.dp).weight(1f)) {
            Text("DRScan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Retinal screening support", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CloudOff, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                Text("OFFLINE", Modifier.padding(start = 5.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HomeView(
    patientId: String, setId: (String) -> Unit,
    patientName: String, setName: (String) -> Unit,
    age: String, setAge: (String) -> Unit,
    busy: Boolean, error: String?, onChoose: () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF073B2D)),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF073B2D), Color(0xFF006948), Color(0xFF00855D)))).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Surface(color = Color.White.copy(alpha = .13f), shape = CircleShape) {
                    Text("PRIVATE · ON-DEVICE AI", Modifier.padding(horizontal = 11.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall, color = ClinicalMint, fontWeight = FontWeight.Bold)
                }
                Text("A clearer view of retinal health", style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Bold)
                Text("Review a fundus image with screening support and a visual focus map.", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .82f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroTag("5 grades")
                    HeroTag("384 × 384")
                    HeroTag("No cloud upload")
                }
            }
        }

        Text("New screening", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Person, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.padding(start = 9.dp)) {
                        Text("Patient details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Optional · saved with this scan", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedTextField(patientId, setId, label = { Text("Patient ID") }, placeholder = { Text("e.g. DR-2048") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp))
                OutlinedTextField(patientName, setName, label = { Text("Patient name") }, placeholder = { Text("Enter patient name") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp))
                OutlinedTextField(age, setAge, label = { Text("Age") }, placeholder = { Text("Age in years") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp))
                Button(
                    onClick = onChoose,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(58.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(21.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Icon(Icons.Filled.AddPhotoAlternate, null)
                    Text(if (busy) "Analyzing on this device…" else "Choose fundus image", Modifier.padding(start = 9.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Row(Modifier.padding(15.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.Info, null, tint = MaterialTheme.colorScheme.primary)
                Text("Screening support only. A qualified eye specialist must confirm findings and determine care.", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun HeroTag(text: String) {
    Surface(color = Color.White.copy(alpha = .12f), shape = RoundedCornerShape(50)) {
        Text(text, Modifier.padding(horizontal = 9.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}

@Composable
private fun ResultView(state: ResultState, onNew: () -> Unit) {
    val prediction = state.prediction
    var showHeat by remember(prediction.grade) { mutableStateOf(prediction.grade > 0) }
    val markedOriginal by produceState<Bitmap?>(initialValue = null, state.image, prediction.heatmap) {
        value = if (prediction.grade > 0) withContext(Dispatchers.Default) { markFocusOnOriginal(state.image, prediction.heatmap) } else null
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Screening result", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (prediction.grade == 0) {
            ImagePanel(state.image, "Original fundus image")
        } else {
            ImagePanel(if (showHeat) prediction.heatmap else markedOriginal ?: state.image, if (showHeat) "AI focus map" else "AI focus location on fundus image")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (showHeat) "Show focus on original image" else "Show AI focus map", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(showHeat, { showHeat = it })
            }
        }
        GradeHeader(prediction.grade, prediction.confidence, prediction.grade >= 2)
        DetailCard("Image quality", prediction.quality, prediction.qualityReason, if (prediction.quality == "Good") Icons.Filled.CheckCircle else Icons.Filled.Warning)
        ProbabilityCard(prediction.probabilities)
        val (recommend, explain) = recommendation(prediction.grade)
        TextBlock("What this means", explain)
        TextBlock("Recommended next step", recommend)
        Text("Inference time: ${prediction.elapsedMs} ms", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DisclaimerCard()
        Button(onClick = onNew, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(15.dp)) { Text("Start another scan") }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun HistoryView(scans: List<ScanEntity>, onClear: () -> Unit, onOpen: (ScanEntity) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("Scan history", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Open a scan to review images and full results.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = CircleShape) {
                Text("${scans.size} scans", Modifier.padding(horizontal = 11.dp, vertical = 7.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
            if (scans.isNotEmpty()) {
                IconButton(onClick = onClear) { Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear scan history", tint = MaterialTheme.colorScheme.error) }
            }
        }
        if (scans.isEmpty()) {
            Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Filled.History, null, modifier = Modifier.size(52.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
                Text("Your scans will appear here", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Complete a scan to create a private history record.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(scans, key = { it.id }) { scan -> HistoryCard(scan, onClick = { onOpen(scan) }) }
            }
        }
    }
}

@Composable
private fun HistoryCard(scan: ScanEntity, onClick: () -> Unit) {
    val thumb by produceState<Bitmap?>(initialValue = null, scan.originalPath) {
        value = withContext(Dispatchers.IO) { decodeSampledBitmap(scan.originalPath, 180, 180) }
    }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (thumb != null) Image(thumb!!.asImageBitmap(), null, Modifier.size(82.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
            else Box(Modifier.size(82.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Image, null, tint = MaterialTheme.colorScheme.primary) }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(scan.patientName.ifBlank { "Unnamed patient" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("ID: ${scan.patientId.ifBlank { "Not provided" }}  ·  Age: ${scan.age?.toString() ?: "—"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(scan.timestamp)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GradePill(scan.grade)
                    Text("${"%.1f".format(scan.confidence * 100)}%", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Text(if (scan.referable) "Referable" else "Routine", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall, color = if (scan.referable) Color(0xFFD97035) else MaterialTheme.colorScheme.primary)
                }
            }
            Icon(Icons.Filled.ChevronRight, "Open scan", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ScanDetailView(scan: ScanEntity, onBack: () -> Unit) {
    var showHeat by remember(scan.id, scan.grade) { mutableStateOf(scan.grade > 0) }
    val original by produceState<Bitmap?>(initialValue = null, scan.originalPath) {
        value = withContext(Dispatchers.IO) { decodeSampledBitmap(scan.originalPath, 1280, 1280) }
    }
    val heatmap by produceState<Bitmap?>(initialValue = null, scan.heatmapPath) {
        value = withContext(Dispatchers.IO) { decodeSampledBitmap(scan.heatmapPath, 1280, 1280) }
    }
    val markedOriginal by produceState<Bitmap?>(initialValue = null, original, heatmap) {
        value = if (scan.grade > 0 && original != null && heatmap != null) withContext(Dispatchers.Default) { markFocusOnOriginal(original!!, heatmap!!) } else null
    }
    val probs = remember(scan.probabilities) {
        runCatching {
            val array = JSONArray(scan.probabilities)
            FloatArray(array.length()) { array.getDouble(it).toFloat() }
        }.getOrElse { FloatArray(5) }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back to scan history") }
            Column(Modifier.padding(start = 4.dp)) {
                Text("Scan details", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(scan.timestamp))}  ·  #${scan.id}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            GradeHeader(scan.grade, scan.confidence, scan.referable)
            val selected = if (scan.grade == 0) original else if (showHeat) heatmap else markedOriginal ?: original
            if (selected != null) ImagePanel(selected, if (scan.grade == 0) "Original fundus image" else if (showHeat) "AI focus map" else "AI focus location on fundus image")
            else Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            if (scan.grade > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (showHeat) "Show focus on original image" else "Show AI focus map", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(showHeat, { showHeat = it })
                }
            }
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Patient details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    DetailLine(Icons.Filled.Person, "Patient name", scan.patientName.ifBlank { "Not provided" })
                    DetailLine(Icons.Filled.Badge, "Patient ID", scan.patientId.ifBlank { "Not provided" })
                    DetailLine(Icons.Filled.CalendarMonth, "Age", scan.age?.let { "$it years" } ?: "Not provided")
                }
            }
            DetailCard("Image quality: ${scan.quality}", scan.quality, scan.qualityReason, if (scan.quality == "Good") Icons.Filled.CheckCircle else Icons.Filled.Warning)
            ProbabilityCard(probs)
            TextBlock("Full explanation", scan.explanation + "\n\n" + gradeClinicalNote(scan.grade))
            TextBlock("Recommendation", scan.recommendation)
            DisclaimerCard()
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun GradeHeader(grade: Int, confidence: Float, referable: Boolean) {
    val accent = gradeColor(grade)
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(accent.copy(alpha = .13f)), contentAlignment = Alignment.Center) {
                Text(grade.toString(), style = MaterialTheme.typography.headlineSmall, color = accent, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("${GradeNames[grade]} · Grade $grade", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${"%.1f".format(confidence * 100)}% confidence", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(shape = CircleShape, color = if (referable) Color(0xFFFFE8DC) else MaterialTheme.colorScheme.secondaryContainer) {
                Text(if (referable) "REFERABLE" else "ROUTINE", Modifier.padding(horizontal = 10.dp, vertical = 7.dp), style = MaterialTheme.typography.labelSmall, color = if (referable) Color(0xFF9C481E) else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun GradePill(grade: Int) {
    Surface(shape = CircleShape, color = gradeColor(grade).copy(alpha = .13f)) {
        Text("Grade $grade · ${GradeNames[grade]}", Modifier.padding(horizontal = 9.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall, color = gradeColor(grade), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ImagePanel(bitmap: Bitmap, label: String) {
    Column {
        Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 7.dp))
        Image(bitmap.asImageBitmap(), contentDescription = label, modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp).clip(RoundedCornerShape(20.dp)).background(Color(0xFF07130F)), contentScale = ContentScale.Fit)
    }
}

/** Creates a focus marker aligned to the same bright fundus crop used for inference. */
private fun markFocusOnOriginal(source: Bitmap, overlay: Bitmap): Bitmap {
    val w = source.width; val h = source.height
    val step = max(1, minOf(w, h) / 500)
    var left = w; var right = 0; var top = h; var bottom = 0
    for (y in 0 until h step step) for (x in 0 until w step step) {
        val color = source.getPixel(x, y)
        if (AndroidColor.red(color) + AndroidColor.green(color) + AndroidColor.blue(color) > 54) {
            left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
        }
    }
    if (right <= left || bottom <= top) { left = 0; top = 0; right = w - 1; bottom = h - 1 }
    val padX = ((right - left) * .015f).toInt(); val padY = ((bottom - top) * .015f).toInt()
    left = (left - padX).coerceAtLeast(0); top = (top - padY).coerceAtLeast(0)
    right = (right + padX).coerceAtMost(w - 1); bottom = (bottom + padY).coerceAtMost(h - 1)
    val cropped = Bitmap.createBitmap(source, left, top, right - left + 1, bottom - top + 1)
    val probeW = minOf(overlay.width, 256); val probeH = minOf(overlay.height, 256)
    val smallOriginal = Bitmap.createScaledBitmap(cropped, probeW, probeH, true)
    val smallOverlay = Bitmap.createScaledBitmap(overlay, probeW, probeH, true)
    val a = IntArray(probeW * probeH); val b = IntArray(a.size)
    smallOriginal.getPixels(a, 0, probeW, 0, 0, probeW, probeH)
    smallOverlay.getPixels(b, 0, probeW, 0, 0, probeW, probeH)
    var maxDelta = 0
    val delta = IntArray(a.size)
    for (i in a.indices) {
        delta[i] = kotlin.math.abs(AndroidColor.red(a[i]) - AndroidColor.red(b[i])) +
            kotlin.math.abs(AndroidColor.green(a[i]) - AndroidColor.green(b[i])) +
            kotlin.math.abs(AndroidColor.blue(a[i]) - AndroidColor.blue(b[i]))
        if (delta[i] > maxDelta) maxDelta = delta[i]
    }
    var sum = 0.0; var xSum = 0.0; var ySum = 0.0
    val cutoff = (maxDelta * .72f).toInt().coerceAtLeast(1)
    for (y in 0 until probeH) for (x in 0 until probeW) {
        val value = delta[y * probeW + x]
        if (value >= cutoff) { val weight = value.toDouble(); sum += weight; xSum += x * weight; ySum += y * weight }
    }
    smallOriginal.recycle(); smallOverlay.recycle()
    if (sum <= 0.0) { if (cropped !== source) cropped.recycle(); return source.copy(Bitmap.Config.ARGB_8888, false) }
    val centerX = (xSum / sum / probeW * cropped.width).toFloat()
    val centerY = (ySum / sum / probeH * cropped.height).toFloat()
    val result = cropped.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(result)
    val radius = minOf(result.width, result.height) * .045f
    val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = minOf(result.width, result.height) * .018f; color = AndroidColor.BLACK; alpha = 210 }
    val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = minOf(result.width, result.height) * .009f; color = AndroidColor.rgb(255, 74, 58) }
    canvas.drawCircle(centerX, centerY, radius, shadow)
    canvas.drawCircle(centerX, centerY, radius, marker)
    if (cropped !== source) cropped.recycle()
    return result
}

private fun gradeClinicalNote(grade: Int): String = when (grade) {
    0 -> "The model assigned Grade 0 (No DR detected). This screening result does not rule out disease; a qualified eye specialist should review symptoms or concerns."
    1 -> "Mild diabetic retinopathy can involve microaneurysms (tiny bulges in retinal blood vessels). This model's grade and focus marker do not confirm a microaneurysm or locate a specific lesion. A qualified eye specialist must review the image."
    else -> "The model's grade and focus marker are screening outputs, not confirmation or precise localization of retinal lesions. A qualified eye specialist must review the image."
}

@Composable
private fun ProbabilityCard(probabilities: FloatArray) {
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text("Grade probabilities", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            GradeNames.forEachIndexed { index, name ->
                val value = probabilities.getOrElse(index) { 0f }.coerceIn(0f, 1f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$index · $name", Modifier.width(125.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LinearProgressIndicator(progress = { value }, modifier = Modifier.weight(1f).height(8.dp).clip(CircleShape), color = gradeColor(index), trackColor = MaterialTheme.colorScheme.surfaceVariant)
                    Text("${"%.1f".format(value * 100)}%", Modifier.width(54.dp).padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun TextBlock(title: String, body: String) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun DetailCard(title: String, value: String, reason: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, null, tint = if (value == "Good") MaterialTheme.colorScheme.primary else Color(0xFFD97035), modifier = Modifier.padding(top = 2.dp))
            Column(Modifier.padding(start = 11.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DetailLine(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(label, Modifier.padding(start = 10.dp).weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DisclaimerCard() {
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.Info, null, tint = MaterialTheme.colorScheme.primary)
            Text("DRScan is a screening support tool and does not replace diagnosis by a qualified eye specialist.", Modifier.padding(start = 9.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BenchmarkView(model: DrScanInference, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<AndroidBenchmarkReport?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back to settings") }
            Text("Benchmark", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Text(
            "Runs the bundled test fundus image locally. The inference result times only ONNX Runtime; the full-flow result also includes opening the image, preprocessing, and creating the CAM focus map.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Test protocol", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("ONNX inference: 10 warm-ups, then 100 timed runs. Image-to-result: 10 complete warm-ups, then 100 timed runs.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(
                    onClick = {
                        running = true
                        error = null
                        report = null
                        scope.launch {
                            try {
                                stage = "Measuring ONNX Runtime inference…"
                                val inferenceTiming = withContext(Dispatchers.IO) {
                                    val bitmap = loadBenchmarkFundus(context)
                                    try { model.benchmarkInference(bitmap, warmups = 10, timedRuns = 100) }
                                    finally { bitmap.recycle() }
                                }
                                stage = "Measuring image-to-result time, including the CAM focus map…"
                                val fullFlowTiming = withContext(Dispatchers.IO) {
                                    benchmarkFullFlow(context, model, warmups = 10, timedRuns = 100)
                                }
                                val apkSize = withContext(Dispatchers.IO) {
                                    File(context.applicationInfo.sourceDir).length() / (1024.0 * 1024.0)
                                }
                                report = AndroidBenchmarkReport(
                                    inference = inferenceTiming,
                                    fullFlow = fullFlowTiming,
                                    phoneModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                                    androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                                    apkSizeMb = apkSize,
                                )
                                stage = "Benchmark complete."
                            } catch (failure: Throwable) {
                                error = failure.message ?: "Benchmark failed"
                                stage = ""
                            } finally {
                                running = false
                            }
                        }
                    },
                    enabled = !running,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (running) "Benchmark running…" else "Run benchmark") }
            }
        }
        if (running) {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text(stage, Modifier.padding(start = 13.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        error?.let { TextBlock("Benchmark error", it) }
        report?.let { result ->
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Results", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("ONNX Runtime inference only", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    DetailLine(Icons.Filled.Brightness6, "Average · 100 runs", "${"%.2f".format(result.inference.averageMs)} ms")
                    DetailLine(Icons.Filled.Brightness6, "Median · 100 runs", "${"%.2f".format(result.inference.medianMs)} ms")
                    HorizontalDivider()
                    Text("Image selection to result", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Text("Includes image loading, crop/resize preprocessing, ONNX inference, quality scoring, and CAM focus map generation.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DetailLine(Icons.Filled.Brightness6, "Average · 100 runs", "${"%.2f".format(result.fullFlow.averageMs)} ms")
                    DetailLine(Icons.Filled.Brightness6, "Median · 100 runs", "${"%.2f".format(result.fullFlow.medianMs)} ms")
                    HorizontalDivider()
                    DetailLine(Icons.Filled.Person, "Phone model", result.phoneModel)
                    DetailLine(Icons.Filled.Info, "Android version", result.androidVersion)
                    DetailLine(Icons.Filled.Info, "Installed APK size", "${"%.2f".format(result.apkSizeMb)} MB")
                }
            }
        }
    }
}

private fun loadBenchmarkFundus(context: android.content.Context): Bitmap {
    val options = BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888 }
    return context.assets.open("benchmark_fundus.png").use { input ->
        BitmapFactory.decodeStream(input, null, options) ?: error("Could not decode benchmark_fundus.png")
    }
}

private fun benchmarkFullFlow(
    context: android.content.Context,
    model: DrScanInference,
    warmups: Int,
    timedRuns: Int,
): TimingSummary {
    repeat(warmups) { runFullBenchmarkPrediction(context, model) }
    val durations = DoubleArray(timedRuns) { runFullBenchmarkPrediction(context, model) }
    val sorted = durations.sortedArray()
    val median = if (sorted.size % 2 == 0) {
        (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
    } else sorted[sorted.size / 2]
    return TimingSummary(durations.average(), median)
}

private fun runFullBenchmarkPrediction(context: android.content.Context, model: DrScanInference): Double {
    val started = System.nanoTime()
    val image = loadBenchmarkFundus(context)
    try {
        val prediction = model.predict(image)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000.0
        prediction.heatmap.recycle()
        return elapsedMs
    } finally {
        image.recycle()
    }
}

@Composable
private fun SettingsView(themeMode: String, onThemeChange: (String) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Choose a comfortable look for DRScan.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Palette, null, tint = MaterialTheme.colorScheme.primary)
                    Text("Appearance", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                ThemeOption("system", "Use device setting", "Follow your phone’s light or dark setting", Icons.Filled.Brightness6, themeMode, onThemeChange)
                ThemeOption("light", "Light", "Bright clinical surfaces", Icons.Filled.LightMode, themeMode, onThemeChange)
                ThemeOption("dark", "Dark", "Low-light viewing", Icons.Filled.Settings, themeMode, onThemeChange)
            }
        }
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.padding(start = 10.dp)) {
                    Text("Private on this device", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("AI inference and saved scan history stay in this app. DRScan works offline.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ThemeOption(mode: String, title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: String, onSelect: (String) -> Unit) {
    val active = selected == mode
    Surface(
        modifier = Modifier.fillMaxWidth().clickable { onSelect(mode) },
        shape = RoundedCornerShape(15.dp),
        color = if (active) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .62f) else MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f)),
    ) {
        Row(Modifier.padding(horizontal = 13.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(start = 11.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected = active, onClick = { onSelect(mode) })
        }
    }
}

private fun recommendation(grade: Int): Pair<String, String> = when (grade) {
    0 -> "No diabetic retinopathy signs were detected by this screening model. Continue routine eye examinations as advised by an eye-care professional." to "The model assigned the image to grade 0, which represents no visible diabetic retinopathy in this grading scheme."
    1 -> "Arrange routine follow-up with an eye-care professional and continue recommended diabetes eye screening." to "The model assigned the image to grade 1, which represents mild signs in this grading scheme."
    else -> "Please arrange a timely assessment with a qualified eye specialist. A specialist can confirm the findings and advise on care." to "The model assigned the image to grade $grade (${GradeNames[grade]}). Grades 2-4 are flagged as referable for specialist review."
}

private fun gradeColor(grade: Int): Color = when (grade) {
    0 -> Color(0xFF16845B)
    1 -> Color(0xFF708F2B)
    2 -> Color(0xFFBC7A21)
    3 -> Color(0xFFD45D32)
    else -> Color(0xFFB93847)
}

private fun decodeSampledBitmap(path: String, requestedWidth: Int, requestedHeight: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= requestedWidth && bounds.outHeight / (sample * 2) >= requestedHeight) sample *= 2
    return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = max(1, sample); inPreferredConfig = Bitmap.Config.ARGB_8888 })
}
