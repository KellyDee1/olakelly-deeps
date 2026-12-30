package com.olakelly.deeps

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DeepsHome() }
    }
}

@Composable
fun DeepsHome() {
    var selected by remember { mutableStateOf("Live Avatar") }

    MaterialTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF090914))
                .padding(20.dp)
        ) {
            Text(
                "OLAKELLY DEEPS",
                color = Color.White,
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold
            )
            Text("Private AI Identity Platform", color = Color.LightGray)

            Spacer(Modifier.height(24.dp))

            Text("Welcome", color = Color.White, fontSize = 22.sp)
            Text(
                "Your live avatar workspace starts here.",
                color = Color.LightGray
            )

            Spacer(Modifier.height(20.dp))

            listOf("Live Avatar", "My Identity", "Animation Studio").forEach {
                Surface(
                    onClick = { selected = it },
                    color = if (selected == it)
                        Color(0xFF292344) else Color(0xFF17172A),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                ) {
                    Text(
                        it,
                        color = Color.White,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Text(selected, color = Color.White, fontSize = 18.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                "Android foundation ready. Live face tracking and avatar rendering will be added next.",
                color = Color.LightGray
            )
        }
    }
}
