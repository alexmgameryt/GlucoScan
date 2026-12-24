package com.glucoscan.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GlucoScanScreen() }
    }

    @Composable
    private fun GlucoScanScreen() {
        var extracted by remember { mutableStateOf("Selecciona una foto de la etiqueta nutricional para empezar.") }
        var status by remember { mutableStateOf("Listo para analizar") }
        var sugar by remember { mutableStateOf<Double?>(null) }
        var carbs by remember { mutableStateOf<Double?>(null) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                status = "Leyendo etiqueta…"
                try {
                    val image = InputImage.fromFilePath(this, uri)
                    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)
                        .addOnSuccessListener { result ->
                            extracted = result.text.ifBlank { "No se ha detectado texto. Prueba con una foto más nítida." }
                            val parsed = parseNutrition(result.text)
                            sugar = parsed.first
                            carbs = parsed.second
                            status = "Análisis completado"
                        }
                        .addOnFailureListener { status = "No se pudo leer la imagen: ${it.localizedMessage}" }
                } catch (e: Exception) { status = "Error al abrir la imagen: ${e.localizedMessage}" }
            }
        }
        MaterialTheme {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("GlucoScan", style = MaterialTheme.typography.headlineLarge)
                    Text("Escanea. Comprende. Decide.", style = MaterialTheme.typography.titleMedium)
                    Text("Analizador orientativo de etiquetas nutricionales. No sustituye el consejo de un profesional sanitario.", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) { Text("Seleccionar foto de etiqueta") }
                    Text(status, style = MaterialTheme.typography.labelLarge)
                    HorizontalDivider()
                    Text("Resultados detectados", style = MaterialTheme.typography.titleLarge)
                    ResultLine("Azúcares", sugar)
                    ResultLine("Hidratos de carbono", carbs)
                    Text("Valores por 100 g/ml cuando la etiqueta indique esa referencia. Comprueba siempre el texto original.", style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                    Text("Texto reconocido", style = MaterialTheme.typography.titleMedium)
                    Text(extracted, style = MaterialTheme.typography.bodyMedium)
                    Text("Aviso: el OCR puede cometer errores. Verifica los valores en el envase antes de tomar decisiones.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    @Composable
    private fun ResultLine(label: String, value: Double?) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(value?.let { String.format(Locale.getDefault(), "%.1f g", it) } ?: "—", style = MaterialTheme.typography.titleMedium)
        }
    }

    private fun parseNutrition(text: String): Pair<Double?, Double?> {
        fun find(pattern: Regex): Double? = pattern.find(text.lowercase(Locale.ROOT))?.groupValues?.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull()
        val number = "([0-9]+(?:[.,][0-9]+)?)"
        val sugar = find(Regex("(?:de los cuales\\s*)?az[uú]cares?[^0-9]{0,20}$number"))
        val carbs = find(Regex("(?:hidratos de carbono|carbohidratos)[^0-9]{0,20}$number"))
        return sugar to carbs
    }
}