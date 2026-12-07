package com.gontijotech.ggufchat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gontijotech.ggufchat.engine.LlamaEngine
import com.gontijotech.ggufchat.ui.ChatScreen

class MainActivity : ComponentActivity() {

    private var engine: LlamaEngine? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val initResult = runCatching {
            val created = LlamaEngine()
            engine = created
            created
        }

        setContent {
            MaterialTheme {
                val activeEngine = initResult.getOrNull()
                if (activeEngine != null) {
                    ChatScreen(engine = activeEngine)
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Erro ao iniciar: ${initResult.exceptionOrNull()?.localizedMessage ?: "desconhecido"}"
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        runCatching { engine?.release() }
        super.onDestroy()
    }
}
