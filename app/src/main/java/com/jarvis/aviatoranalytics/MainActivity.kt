
package com.jarvis.aviatoranalytics

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            JarvisScreen()
        }
    }
}

@Composable
fun JarvisScreen() {
    val background = Color(0xFF10141D)
    val gold = Color(0xFFFFC857)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "JARVIS",
            color = gold,
            fontSize = 34.sp
        )

        Text(
            text = "AVIATOR ANALYTICS",
            color = Color.White
        )

        Spacer(modifier = Modifier.height(35.dp))

        Card(
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF202938)
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                Text(
                    text = "PATTERN SCANNER",
                    color = gold
                )

                Spacer(modifier = Modifier.height(15.dp))

                Text(
                    text = "Aguardando leitura da tela...",
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(15.dp))

                Text(
                    text = "Análise estatística: aguardando dados",
                    color = Color.LightGray
                )
            }
        }

        Spacer(modifier = Modifier.height(25.dp))

        Button(onClick = {}) {
            Text("INICIAR SCANNER")
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Análises experimentais, sem garantia de previsão.",
            color = Color.Gray,
            fontSize = 12.sp
        )
    }
}
