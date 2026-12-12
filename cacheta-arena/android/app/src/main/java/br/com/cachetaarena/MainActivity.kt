package br.com.cachetaarena

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Felt = Color(0xFF092F2B)
private val Gold = Color(0xFFE8C56A)
private val Panel = Color(0xFF12443D)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CachetaArenaApp() }
    }
}

@Composable
fun CachetaArenaApp() {
    var tab by remember { mutableStateOf("Mesas") }
    MaterialTheme(colorScheme = darkColorScheme(primary = Gold, background = Felt, surface = Panel)) {
        Scaffold(containerColor = Felt, bottomBar = {
            NavigationBar(containerColor = Panel) {
                listOf("Mesas", "Ranking", "Perfil").forEach {
                    NavigationBarItem(selected = tab == it, onClick = { tab = it },
                        icon = {}, label = { Text(it) })
                }
            }
        }) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item {
                    Text("CACHETA", color = Gold, fontSize = 30.sp, fontWeight = FontWeight.Black)
                    Text("ARENA", color = Color.White, fontSize = 18.sp, letterSpacing = 7.sp)
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.fillMaxWidth().padding(18.dp)) {
                            Text("SALDO DE FICHAS", color = Gold, fontSize = 12.sp)
                            Text("1.000", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                            Text("Fichas virtuais de demonstração", color = Color.LightGray, fontSize = 12.sp)
                        }
                    }
                }
                item { Text(tab.uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                item { TableCard("Mesa iniciante", "2 a 4 jogadores • Fichas virtuais", "Entrar") }
                item { TableCard("Mesa intermediária", "Aguardando jogadores", "Em breve") }
                item { TableCard("Mesa livre", "Partidas amistosas", "Em breve") }
                item {
                    Text("Versão inicial em desenvolvimento. As mesas ainda não estão conectadas a jogadores reais.", color = Color.LightGray, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun TableCard(title: String, subtitle: String, action: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Color.LightGray, fontSize = 12.sp)
            }
            Button(onClick = {}, enabled = false) { Text(action) }
        }
    }
}
