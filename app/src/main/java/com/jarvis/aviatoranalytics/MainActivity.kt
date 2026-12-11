package com.jarvis.aviatoranalytics

import android.content.Context
import android.content.Intent
import android.app.Activity
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import java.util.Locale
import kotlin.math.roundToInt

private val Navy = Color(0xFF10141D)
private val Panel = Color(0xFF202938)
private val Gold = Color(0xFFFFC857)
private val Muted = Color(0xFF9EABBD)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val saved = getSharedPreferences("jarvis_data", Context.MODE_PRIVATE)
        val history = mutableStateListOf<Double>()
        val array = JSONArray(saved.getString("rounds", "[]"))
        for (i in 0 until array.length()) {
            val value = array.optDouble(i, Double.NaN)
            if (value.isFinite() && value >= 1.0) history.add(value)
        }
        setContent {
            JarvisScreen(
                rounds = history,
                onSave = {
                    val json = JSONArray()
                    history.forEach { json.put(it) }
                    saved.edit().putString("rounds", json.toString()).apply()
                }
            )
        }
    }
}

@Composable
private fun JarvisScreen(rounds: MutableList<Double>, onSave: () -> Unit) {
    var entry by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var ocrText by remember { mutableStateOf("") }
    var ocrStatus by remember { mutableStateOf("Escolha uma captura de tela para ler os multiplicadores.") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val autopilotPrefs = remember { context.getSharedPreferences("jarvis_autopilot", Context.MODE_PRIVATE) }
    var autopilotEnabled by remember { mutableStateOf(autopilotPrefs.getBoolean("enabled", true)) }
    val projectionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(context, OverlayCaptureService::class.java).apply {
                putExtra(OverlayCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(OverlayCaptureService.EXTRA_RESULT_DATA, result.data)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) context.startForegroundService(serviceIntent)
            else context.startService(serviceIntent)
        }
    }
    fun requestAutomaticScanner() {
        if (!Settings.canDrawOverlays(context)) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
        } else {
            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(manager.createScreenCaptureIntent())
        }
    }
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            ocrStatus = "Lendo imagem..."
            try {
                val image = InputImage.fromFilePath(context, uri)
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        ocrText = result.text
                        ocrStatus = if (result.text.isBlank()) "Nenhum texto foi encontrado. Tente outra captura." else "Leitura concluída. Confira o texto antes de importar."
                    }
                    .addOnFailureListener { ocrStatus = "Não foi possível ler essa imagem. Tente outra captura." }
            } catch (_: Exception) { ocrStatus = "Não foi possível abrir a imagem selecionada." }
        }
    }
    val recent = rounds.takeLast(20).reversed()
    val average = if (rounds.isEmpty()) 0.0 else rounds.average()
    val low = rounds.count { it < 2.0 }
    val medium = rounds.count { it >= 2.0 && it < 10.0 }
    val high = rounds.count { it >= 10.0 }
    val lowPercent = if (rounds.isEmpty()) 0 else (low * 100.0 / rounds.size).roundToInt()
    val lastFive = rounds.takeLast(5)
    val lastFiveAverage = if (lastFive.isEmpty()) 0.0 else lastFive.average()
    val sample = rounds.takeLast(100)
    val sampleSize = sample.size
    val bandLow = sample.count { it < 2.0 }
    val bandMid = sample.count { it >= 2.0 && it < 10.0 }
    val bandHigh = sample.count { it >= 10.0 }
    val pctLow = if (sampleSize == 0) 0 else (bandLow * 100.0 / sampleSize).roundToInt()
    val pctMid = if (sampleSize == 0) 0 else (bandMid * 100.0 / sampleSize).roundToInt()
    val pctHigh = if (sampleSize == 0) 0 else (bandHigh * 100.0 / sampleSize).roundToInt()
    val mostFrequentBand = when {
        sampleSize == 0 -> "Aguardando histórico"
        pctLow >= pctMid && pctLow >= pctHigh -> "Abaixo de 2,00x"
        pctMid >= pctHigh -> "De 2,00x a 9,99x"
        else -> "10,00x ou mais"
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Gold, background = Navy, surface = Panel,
        onPrimary = Navy, onBackground = Color.White, onSurface = Color.White
    )) {
        Column(Modifier.fillMaxSize().background(Navy).padding(18.dp)) {
            Text("JARVIS", color = Gold, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Text("AVIATOR ANALYTICS", color = Color.White, fontSize = 13.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(18.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("SCANNER DE RODADAS", color = Gold, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("O scanner usa a captura de tela do Android e OCR para ler multiplicadores visíveis em diferentes aplicativos e sites. Funciona quando os resultados estão legíveis na tela; telas protegidas ou gráficos sem texto podem não ser reconhecidos. As estimativas são estatísticas, não garantias.", color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { requestAutomaticScanner() }, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF76D7A5), contentColor = Navy)
                    ) { Text("ATIVAR SCANNER AUTOMÁTICO FLUTUANTE", fontWeight = FontWeight.Bold) }
                    Text("Escolha compartilhar a tela inteira. O scanner não depende de um site específico; mantenha o histórico de multiplicadores visível.", color = Muted, fontSize = 10.sp)
                    Spacer(Modifier.height(10.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF182F2A)), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("AUTOPILOTO — DUAS ENTRADAS SIMULADAS", color = Color(0xFF76D7A5), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text("Entrada e retirada virtuais; nenhuma aposta real é enviada.", color = Muted, fontSize = 10.sp)
                                }
                                Switch(checked = autopilotEnabled, onCheckedChange = {
                                    autopilotEnabled = it
                                    autopilotPrefs.edit().putBoolean("enabled", it).apply()
                                })
                            }
                            Text("Estratégia somente simulada por rodada: R$3 com alvo de 2,00x + R$7 com alvo de 1,30x. Exposição simulada: R$10 por rodada. Trava diária: perda máxima planejada de R$50 e meta de ganho de R$200; ao atingir os limites, novas rodadas simuladas são interrompidas. Nenhuma aposta real é enviada.", color = Color.White, fontSize = 10.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    var observerStatus by remember {
                        mutableStateOf(
                            "Aguardando leitura da tela. Ative o serviço JARVIS nas configurações de Acessibilidade."
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("CONFIGURAR RECONHECIMENTO DA TELA") }
                    OutlinedButton(
                        onClick = {
                            val p = context.getSharedPreferences("jarvis_autopilot", Context.MODE_PRIVATE)
                            val bet = p.getBoolean("observer_bet_found", false)
                            val cash = p.getBoolean("observer_cashout_found", false)
                            val labels = p.getString("observer_labels", "").orEmpty()
                            observerStatus = "Tela: " + p.getString("observer_package", "não identificada") +
                                "\\nBotão apostar: " + if (bet) "texto detectado" else "não detectado" +
                                "\\nRetirada: " + if (cash) "texto detectado" else "não detectado" +
                                "\\nTextos: " + labels.ifBlank { "nenhum texto acessível" }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("ATUALIZAR CONTROLES DETECTADOS") }
                    Text(observerStatus, color = Muted, fontSize = 10.sp)
                    Text(
                        "O reconhecimento apenas lê rótulos acessíveis. Não clica nem envia apostas reais; sites podem ocultar controles do Android.",
                        color = Muted, fontSize = 10.sp
                    )
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = entry, onValueChange = { entry = it; error = "" },
                        modifier = Modifier.fillMaxWidth(), label = { Text("Multiplicador (ex.: 2,35)") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            focusedBorderColor = Gold, unfocusedBorderColor = Muted,
                            focusedLabelColor = Gold, unfocusedLabelColor = Muted
                        )
                    )
                    if (error.isNotBlank()) Text(error, color = Color(0xFFFF8585), fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { imagePicker.launch("image/*") },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("LER CAPTURA DE TELA (OCR)") }
                    Text(ocrStatus, color = Muted, fontSize = 11.sp)
                    if (ocrText.isNotBlank()) {
                        Text(ocrText.take(700), color = Color.White, fontSize = 11.sp, maxLines = 5)
                        OutlinedButton(
                            onClick = {
                                val matches = Regex("""(?i)(\d{1,6}[.,]\d{1,4})\s*x?""").findAll(ocrText)
                                    .mapNotNull { it.groupValues[1].replace(",", ".").toDoubleOrNull() }
                                    .filter { it >= 1.0 && it <= 1000000.0 }
                                    .toList()
                                if (matches.isEmpty()) {
                                    ocrStatus = "Não encontrei multiplicadores. Digite manualmente."
                                } else {
                                    rounds.addAll(matches)
                                    onSave()
                                    ocrText = ""
                                    ocrStatus = matches.size.toString() + " valores importados. Confira o histórico."
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("IMPORTAR VALORES LIDOS") }
                    }
                    Button(
                        onClick = {
                            val parsed = entry.trim().replace(",", ".").toDoubleOrNull()
                            if (parsed == null || !parsed.isFinite() || parsed < 1.0 || parsed > 1000000.0) {
                                error = "Digite um multiplicador válido, a partir de 1,00x."
                            } else {
                                rounds.add(parsed); onSave(); entry = ""; error = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Navy)
                    ) { Text("ADICIONAR RODADA", fontWeight = FontWeight.Bold) }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("RESUMO ESTATÍSTICO", color = Gold, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard("Rodadas", rounds.size.toString(), Modifier.weight(1f))
                StatCard("Média geral", if (rounds.isEmpty()) "—" else String.format(Locale.US, "%.2fx", average), Modifier.weight(1f))
                StatCard("Média últimas 5", if (lastFive.isEmpty()) "—" else String.format(Locale.US, "%.2fx", lastFiveAverage), Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(13.dp)) {
                    Text("Distribuição do histórico", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text("Abaixo de 2,00x: $low ($lowPercent%)", color = Color(0xFFFF8585), fontSize = 13.sp)
                    Text("De 2,00x a 9,99x: $medium", color = Gold, fontSize = 13.sp)
                    Text("10,00x ou mais: $high", color = Color(0xFF76D7A5), fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(13.dp)) {
                    Text("ESTIMATIVA ESTATÍSTICA — PRÓXIMA RODADA", color = Gold, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(if (sampleSize == 0) "Aguardando rodadas para calcular as faixas." else "Faixa com maior frequência histórica: $mostFrequentBand", color = Color.White, fontSize = 13.sp)
                    Text(if (sampleSize == 0) "Sem dados" else "Estimativa baseada nas últimas $sampleSize rodadas: abaixo de 2x $pctLow% • 2x–9,99x $pctMid% • 10x+ $pctHigh%", color = Gold, fontSize = 12.sp)
                    Spacer(Modifier.height(5.dp))
                    Text("Abaixo de 2,00x: $pctLow%  •  2,00x–9,99x: $pctMid%  •  10,00x+: $pctHigh%", color = Muted, fontSize = 11.sp)
                    Spacer(Modifier.height(5.dp))
                    Text(
                        if (sampleSize < 30) "Amostra pequena: registre pelo menos 30 rodadas para uma leitura histórica mais estável."
                        else "Base: até 100 rodadas recentes. São frequências observadas, não uma previsão confiável: cada rodada pode ser independente.",
                        color = Muted, fontSize = 11.sp
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ÚLTIMAS RODADAS", color = Gold, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { rounds.clear(); onSave() }, enabled = rounds.isNotEmpty()) {
                    Text("LIMPAR", color = Color(0xFFFF8585))
                }
            }
            if (recent.isEmpty()) {
                Text("Nenhuma rodada registrada ainda.", color = Muted, fontSize = 13.sp)
            } else {
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(recent) { index, value ->
                        Row(
                            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(horizontal = 13.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("#${rounds.size - index}", color = Muted, modifier = Modifier.weight(1f))
                            Text(String.format(Locale.US, "%.2fx", value), color = when {
                                value < 2.0 -> Color(0xFFFF8585)
                                value < 10.0 -> Gold
                                else -> Color(0xFF76D7A5)
                            }, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Text("Estatística descritiva. Resultados aleatórios não são previsíveis.", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(13.dp)) {
        Column(Modifier.padding(11.dp)) {
            Text(label, color = Muted, fontSize = 10.sp)
            Spacer(Modifier.height(5.dp))
            Text(value, color = Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}