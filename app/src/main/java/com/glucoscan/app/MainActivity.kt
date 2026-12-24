package com.glucoscan.app

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import java.util.concurrent.Executors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.text.Normalizer
import java.util.Locale

private data class NutritionResult(
    val carbsPer100: Double? = null,
    val sugarsPer100: Double? = null
)

class MainActivity : ComponentActivity() {
    private var pendingCameraUri: Uri? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GlucoScanScreen() }
    }

    @Composable
    private fun GlucoScanScreen() {
        var status by remember { mutableStateOf("Listo para analizar") }
        var extracted by remember { mutableStateOf("Haz una foto de la tabla nutricional o selecciona una o varias imágenes.") }
        var nutrition by remember { mutableStateOf(NutritionResult()) }
        var portionText by remember { mutableStateOf("100") }
        var imageCount by remember { mutableIntStateOf(0) }
        var busy by remember { mutableStateOf(false) }
        var showBarcodeScanner by remember { mutableStateOf(false) }
        var scannedCode by remember { mutableStateOf("") }
        val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> showBarcodeScanner = granted }

        fun finishAnalysis(texts: List<String>) {
            extracted = texts.filter { it.isNotBlank() }.joinToString("\n\n──────────\n\n")
            nutrition = NutritionParser.parse(texts.joinToString("\n"))
            status = if (texts.any { it.isNotBlank() }) "Análisis terminado" else "No se ha podido leer texto"
            busy = false
        }

        fun analyzeUris(uris: List<Uri>) {
            if (uris.isEmpty()) return
            busy = true
            imageCount = uris.size
            status = "Analizando ${uris.size} imagen(es)…"
            val images = mutableListOf<InputImage>()
            val errors = mutableListOf<String>()
            uris.forEach { uri ->
                try {
                    images.add(InputImage.fromFilePath(this, uri))
                } catch (e: Exception) {
                    errors.add("No se pudo abrir una imagen: ${e.localizedMessage ?: "error desconocido"}")
                }
            }
            if (images.isEmpty()) {
                extracted = errors.joinToString("\n")
                status = "No se pudieron abrir las imágenes"
                busy = false
            } else {
                recognize(images) { results -> finishAnalysis(results + errors) }
            }
        }

        val galleryPicker = rememberLauncherForActivityResult(
            ActivityResultContracts.PickMultipleVisualMedia(10)
        ) { uris -> analyzeUris(uris) }

        val cameraLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.TakePicture()
        ) { saved ->
            val uri = pendingCameraUri
            if (saved && uri != null) analyzeUris(listOf(uri))
            else status = "Foto cancelada"
        }

        MaterialTheme(
            colorScheme = lightColorScheme(
                primary = Color(0xFF087F5B),
                onPrimary = Color.White,
                secondary = Color(0xFF55A88B),
                background = Color(0xFFF4F8F5),
                surface = Color.White
            )
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        androidx.compose.foundation.Image(
                            painter = painterResource(id = com.glucoscan.app.R.drawable.ic_launcher_foreground),
                            contentDescription = "Logo de GlucoScan",
                            modifier = Modifier.size(52.dp)
                        )
                        Column {
                            Text("GlucoScan", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            Text("Entiende lo que comes", color = Color(0xFF527064))
                        }
                    }

                    Card(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Escáner QR y código de barras", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("Enfoca el código del envase. La lectura se realiza automáticamente.")
                            Button(onClick = {
                                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) showBarcodeScanner = !showBarcodeScanner
                                else permissionLauncher.launch(Manifest.permission.CAMERA)
                            }, modifier = Modifier.fillMaxWidth()) { Text(if (showBarcodeScanner) "Cerrar escáner" else "Abrir cámara en directo") }
                            if (showBarcodeScanner) LiveBarcodeScanner(onDetected = { value -> scannedCode = value; showBarcodeScanner = false })
                            if (scannedCode.isNotBlank()) {
                                Text("Código detectado: $scannedCode", fontWeight = FontWeight.Bold)
                                Text("Puedes consultar el producto por este código o fotografiar la etiqueta para leer ingredientes e información nutricional.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    Card(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Analiza una etiqueta", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("Fotografía la tabla nutricional con buena luz y encuadra los valores.")
                            Button(
                                onClick = {
                                    try {
                                        val file = File.createTempFile("glucoscan_", ".jpg", cacheDir)
                                        val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", file)
                                        pendingCameraUri = uri
                                        cameraLauncher.launch(uri)
                                    } catch (e: Exception) {
                                        status = "No se pudo iniciar la cámara: ${e.localizedMessage}"
                                    }
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Hacer foto con la cámara") }
                            OutlinedButton(
                                onClick = {
                                    galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Elegir varias fotos") }
                            Text("Puedes seleccionar hasta 10 imágenes por análisis.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(status, style = MaterialTheme.typography.labelLarge)
                    }

                    Card(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Información nutricional", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            NutrientRow("Hidratos de carbono", nutrition.carbsPer100)
                            NutrientRow("De los cuales azúcares", nutrition.sugarsPer100)
                            Text("Valores detectados por cada 100 g/ml de producto. Comprueba que la etiqueta use esa misma referencia.", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                            HorizontalDivider()
                            Text("Calcula tu ración", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(
                                value = portionText,
                                onValueChange = { portionText = it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }.take(6) },
                                label = { Text("Cantidad que vas a consumir (g/ml)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            val portion = portionText.replace(',', '.').toDoubleOrNull()
                            val carbsPortion = if (portion != null && portion >= 0) nutrition.carbsPer100?.times(portion / 100.0) else null
                            val sugarsPortion = if (portion != null && portion >= 0) nutrition.sugarsPer100?.times(portion / 100.0) else null
                            NutrientRow("Hidratos en tu ración", carbsPortion)
                            NutrientRow("Azúcares en tu ración", sugarsPortion)
                            Assessment(carbsPortion, nutrition.carbsPer100)
                        }
                    }

                    val flaggedIngredients = IngredientChecker.findFlags(extracted)
                    if (flaggedIngredients.isNotEmpty()) {
                        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF4E5))) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Ingredientes detectados para revisar", fontWeight = FontWeight.Bold, color = Color(0xFF8A4B08))
                                flaggedIngredients.forEach { Text("• $it") }
                                Text("Esto no determina por sí solo el efecto glucémico del producto.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Card(shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Texto leído por la cámara", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(extracted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text(
                        "Importante: GlucoScan es una ayuda orientativa, no una recomendación médica. La valoración no tiene en cuenta tu glucemia actual, medicación, pauta de insulina ni el resto de tu comida. Verifica siempre los datos del envase.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF66756D)
                    )
                }
            }
        }
    }

    private fun recognize(images: List<InputImage>, onFinished: (List<String>) -> Unit) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val results = mutableListOf<String>()
        fun next(index: Int) {
            if (index >= images.size) {
                recognizer.close()
                onFinished(results)
                return
            }
            recognizer.process(images[index])
                .addOnSuccessListener { result ->
                    results.add(result.text)
                    next(index + 1)
                }
                .addOnFailureListener { error ->
                    results.add("Error leyendo imagen ${index + 1}: ${error.localizedMessage ?: "desconocido"}")
                    next(index + 1)
                }
        }
        next(0)
    }

    @Composable
    private fun NutrientRow(label: String, value: Double?) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(
                value?.let { String.format(Locale("es", "ES"), "%.1f g", it) } ?: "No detectado",
                fontWeight = FontWeight.Bold,
                color = if (value == null) Color.Gray else Color(0xFF087F5B)
            )
        }
    }

    @Composable
    private fun Assessment(carbsPerPortion: Double?, carbsPer100: Double?) {
        val message = when {
            carbsPer100 == null -> "No hay datos suficientes para valorar este producto. Prueba otra foto donde se vea la tabla completa."
            carbsPerPortion == null -> "Introduce el tamaño de la ración para calcular los hidratos que consumirías."
            carbsPerPortion <= 5.0 -> "La ración contiene pocos hidratos."
            carbsPerPortion <= 15.0 -> "La ración contiene una cantidad intermedia de hidratos."
            else -> "La ración contiene una cantidad elevada de hidratos."
        }
        val title = when {
            carbsPer100 == null || carbsPerPortion == null -> "Valoración no disponible"
            carbsPerPortion <= 5.0 -> "Menor cantidad de hidratos"
            carbsPerPortion <= 15.0 -> "Vigila la cantidad de la ración"
            else -> "Ración alta en hidratos"
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF4EE)), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontWeight = FontWeight.Bold, color = Color(0xFF145C43))
                Text(message, color = Color(0xFF315447))
                Text("Orientación basada en los hidratos calculados para la ración; no significa que el alimento sea seguro o inseguro para ti.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF52685E))
            }
        }
    }
}

private object NutritionParser {
    private val numberRegex = Regex("(\\d{1,4}(?:[.,]\\d{1,2})?)\\s*(?:g|gr)?", RegexOption.IGNORE_CASE)

    fun parse(raw: String): NutritionResult {
        val lines = raw.lines().map { normalize(it) }.filter { it.isNotBlank() }
        val carbs = findValue(lines, listOf("hidratos de carbono", "carbohidratos"))
        val sugars = findValue(lines, listOf("azucares"))
        return NutritionResult(carbs, sugars)
    }

    private fun findValue(lines: List<String>, labels: List<String>): Double? {
        for (i in lines.indices) {
            val line = lines[i]
            val match = labels.map { label -> label to line.indexOf(label) }
                .filter { it.second >= 0 }
                .minByOrNull { it.second } ?: continue
            val afterLabel = line.substring((match.second + match.first.length).coerceIn(0, line.length))
            numberRegex.find(afterLabel)?.groupValues?.getOrNull(1)?.let { parseNumber(it)?.let { value -> return value } }
            if (i + 1 < lines.size) {
                numberRegex.find(lines[i + 1])?.groupValues?.getOrNull(1)?.let { parseNumber(it)?.let { value -> return value } }
            }
        }
        return null
    }
    private fun parseNumber(value: String): Double? = value.replace(',', '.').toDoubleOrNull()

    private fun normalize(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
}


@Composable
private fun LiveBarcodeScanner(onDetected: (String) -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }
    AndroidView(
        modifier = Modifier.fillMaxWidth().height(280.dp),
        factory = { ctx ->
            val view = PreviewView(ctx)
            view.scaleType = PreviewView.ScaleType.FILL_CENTER
            val future = ProcessCameraProvider.getInstance(ctx)
            future.addListener({
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                val scanner = BarcodeScanning.getClient(
                    com.google.mlkit.vision.barcode.BarcodeScannerOptions.Builder()
                        .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build()
                )
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(executor) { proxy ->
                    val media = proxy.image
                    if (media == null) proxy.close() else {
                        scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
                            .addOnSuccessListener { list -> list.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue?.let(onDetected) }
                            .addOnCompleteListener { proxy.close() }
                    }
                }
                try {
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                } catch (_: Exception) { }
            }, ContextCompat.getMainExecutor(ctx))
            view
        }
    )
}

private object IngredientChecker {
    private val terms = listOf("dextrosa", "jarabe de glucosa", "maltodextrina", "azúcar invertido", "maltitol", "sorbitol", "fructosa", "sacarosa", "glucosa")
    fun findFlags(text: String): List<String> {
        val normalized = java.text.Normalizer.normalize(text.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return terms.filter {
            val term = java.text.Normalizer.normalize(it.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
            normalized.contains(term)
        }.distinct()
    }
}
