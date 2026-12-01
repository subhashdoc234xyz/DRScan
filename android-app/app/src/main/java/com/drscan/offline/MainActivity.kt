package com.drscan.offline

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.Date
import org.json.JSONArray

class MainActivity : ComponentActivity() {
    private lateinit var inference: DrScanInference
    private lateinit var db: ScanDatabase
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inference = DrScanInference(this)
        db = ScanDatabase.get(this)
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF166B69), secondary = androidx.compose.ui.graphics.Color(0xFF43A99D))) { DrScanApp(inference, db) } }
    }
    override fun onDestroy() { if (::inference.isInitialized) inference.close(); super.onDestroy() }
}

private enum class Page { Home, History, Settings }
private data class ResultState(val image: Bitmap, val prediction: Prediction, val patientId: String, val patientName: String, val age: Int?)

@Composable
private fun DrScanApp(model: DrScanInference, db: ScanDatabase) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scans by db.scans().observeAll().collectAsStateWithLifecycle(initialValue = emptyList())
    var page by remember { mutableStateOf(Page.Home) }
    var patientId by remember { mutableStateOf("") }
    var patientName by remember { mutableStateOf("") }
    var ageText by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<ResultState?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            busy = true; error = null
            val pid = patientId; val pname = patientName; val age = ageText.toIntOrNull()
            scope.launch {
                try {
                    val pair = withContext(Dispatchers.IO) {
                        val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: error("Could not open image")
                        bitmap to model.predict(bitmap)
                    }
                    val (original, prediction) = pair
                    val dir = File(context.filesDir, "scans").apply { mkdirs() }
                    val originalFile = File(dir, "${System.currentTimeMillis()}_original.jpg")
                    val heatFile = File(dir, "${System.currentTimeMillis()}_heatmap.jpg")
                    withContext(Dispatchers.IO) {
                        FileOutputStream(originalFile).use { original.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                        FileOutputStream(heatFile).use { prediction.heatmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                        val gradeName = listOf("No DR", "Mild", "Moderate", "Severe", "Proliferative")[prediction.grade]
                        val (recommendation, explanation) = recommendation(prediction.grade, gradeName)
                        val probs = JSONArray().also { a -> prediction.probabilities.forEach { a.put(it.toDouble()) } }.toString()
                        db.scans().insert(ScanEntity(patientId = pid, patientName = pname, age = age, timestamp = System.currentTimeMillis(), grade = prediction.grade, confidence = prediction.confidence, probabilities = probs, referable = prediction.grade >= 2, recommendation = recommendation, explanation = explanation, quality = prediction.quality, qualityReason = prediction.qualityReason, originalPath = originalFile.absolutePath, heatmapPath = heatFile.absolutePath))
                    }
                    result = ResultState(original, prediction, pid, pname, age)
                } catch (t: Throwable) { error = t.message ?: "Prediction failed" }
                finally { busy = false }
            }
        }
    }
    Scaffold(bottomBar = { NavigationBar { Page.entries.forEach { item -> NavigationBarItem(selected = page == item, onClick = { page = item; result = null }, icon = { Text(when (item) { Page.Home -> "◉"; Page.History -> "▤"; Page.Settings -> "⚙" }) }, label = { Text(item.name) }) } } }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text("DRScan", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Offline diabetic retinopathy screening support", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(18.dp))
            when (page) {
                Page.Home -> if (result != null) ResultView(result!!, onNew = { result = null }) else HomeView(patientId, { patientId = it }, patientName, { patientName = it }, ageText, { ageText = it }, busy, error, { picker.launch("image/*") })
                Page.History -> HistoryView(scans)
                Page.Settings -> SettingsView(model)
            }
        }
    }
}

@Composable
private fun HomeView(patientId: String, setId: (String) -> Unit, patientName: String, setName: (String) -> Unit, age: String, setAge: (String) -> Unit, busy: Boolean, error: String?, choose: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("New scan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(patientId, setId, label = { Text("Patient ID (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(patientName, setName, label = { Text("Patient name (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(age, setAge, label = { Text("Age (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Button(onClick = choose, enabled = !busy, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text(if (busy) "Analyzing on this device…" else "Choose fundus image") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        Card { Text("Screening support only. A qualified eye specialist must confirm findings and determine care.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun ResultView(state: ResultState, onNew: () -> Unit) {
    var showHeat by remember { mutableStateOf(true) }
    val p = state.prediction
    val names = listOf("No DR", "Mild", "Moderate", "Severe", "Proliferative")
    val (rec, exp) = recommendation(p.grade, names[p.grade])
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Scan result", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Image((if (showHeat) p.heatmap else state.image).asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 340.dp))
        Row(verticalAlignment = Alignment.CenterVertically) { Text(if (showHeat) "CAM heatmap" else "Original image", Modifier.weight(1f)); Switch(showHeat, { showHeat = it }) }
        Text("Grade ${p.grade}: ${names[p.grade]}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Confidence: ${"%.1f".format(p.confidence * 100)}%   •   ${if (p.grade >= 2) "Referable" else "Not referable"}")
        Text("Image quality: ${p.quality} — ${p.qualityReason}")
        p.probabilities.forEachIndexed { i, v -> Text("${names[i]}: ${"%.1f".format(v * 100)}%") }
        Text(rec, fontWeight = FontWeight.Medium)
        Text(exp)
        Text("Inference: ${p.elapsedMs} ms", style = MaterialTheme.typography.bodySmall)
        Text("DRScan is a screening support tool and does not replace diagnosis by a qualified eye specialist.", style = MaterialTheme.typography.bodySmall)
        Button(onClick = onNew, modifier = Modifier.fillMaxWidth()) { Text("New scan") }
    }
}

@Composable
private fun HistoryView(scans: List<ScanEntity>) {
    if (scans.isEmpty()) { Text("No scans saved yet. Completed scans are stored on this device."); return }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(scans, key = { it.id }) { scan ->
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${scan.patientName.ifBlank { scan.patientId.ifBlank { "Scan ${scan.id}" } }} — Grade ${scan.grade}: ${listOf("No DR", "Mild", "Moderate", "Severe", "Proliferative")[scan.grade]}", fontWeight = FontWeight.SemiBold)
                Text("${DateFormat.getDateTimeInstance().format(Date(scan.timestamp))} • ${"%.1f".format(scan.confidence * 100)}% confidence • Quality ${scan.quality}")
                Text("${scan.recommendation}", style = MaterialTheme.typography.bodySmall)
            } }
        }
    }
}

@Composable
private fun SettingsView(model: DrScanInference) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Offline Mode – AI runs on this device", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("No backend connection is used. Images and scan history stay in app-private storage.")
            Text("Model version: ${model.modelVersion}")
            Text("Model size: ${"%.2f".format(model.modelSizeBytes / 1024.0 / 1024.0)} MB")
        } }
        Text("DRScan provides screening support and is not a medical diagnosis.")
    }
}

private fun recommendation(grade: Int, gradeName: String): Pair<String, String> = when (grade) {
    0 -> "No diabetic retinopathy signs were detected by this screening model. Continue routine eye examinations as advised by an eye-care professional." to "The model assigned the image to grade 0, which represents no visible diabetic retinopathy in this grading scheme."
    1 -> "Arrange routine follow-up with an eye-care professional and continue recommended diabetes eye screening." to "The model assigned the image to grade 1, which represents mild signs in this grading scheme."
    else -> "Please arrange a timely assessment with a qualified eye specialist. A specialist can confirm the findings and advise on care." to "The model assigned the image to grade $grade ($gradeName). Grades 2-4 are flagged as referable for specialist review."
}
