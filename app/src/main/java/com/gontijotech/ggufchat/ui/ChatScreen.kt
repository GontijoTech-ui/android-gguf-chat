package com.gontijotech.ggufchat.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gontijotech.ggufchat.data.ChatMessage
import com.gontijotech.ggufchat.data.Sender
import com.gontijotech.ggufchat.engine.LlamaEngine
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private fun copyUriToInternalCache(context: Context, uri: Uri): String? {
    return runCatching {
        val targetFile = File(context.cacheDir, "active_model.gguf")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(targetFile, false).use { output ->
                input.copyTo(output)
            }
        } ?: return null
        targetFile.absolutePath
    }.getOrNull()
}

private fun buildTranscriptPrompt(
    systemPrompt: String,
    messages: List<ChatMessage>,
    latestUserInput: String
): String {
    val sb = StringBuilder()
    if (systemPrompt.isNotBlank()) {
        sb.append("System: ").append(systemPrompt.trim()).append("\n\n")
    }
    for (msg in messages) {
        if (msg.text.isBlank()) continue
        when (msg.sender) {
            Sender.USER -> sb.append("User: ").append(msg.text.trim()).append("\n")
            Sender.ASSISTANT -> sb.append("Assistant: ").append(msg.text.trim()).append("\n")
            Sender.SYSTEM -> Unit
        }
    }
    sb.append("User: ").append(latestUserInput.trim()).append("\nAssistant: ")
    return sb.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(engine: LlamaEngine) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val messages = remember { mutableStateListOf<ChatMessage>() }
    var inputText by remember { mutableStateOf("") }
    var systemPrompt by remember {
        mutableStateOf("És um assistente útil, claro e direto em português.")
    }
    var modelLabel by remember { mutableStateOf("Nenhum modelo carregado") }
    var isModelReady by remember { mutableStateOf(false) }
    var isGenerating by remember { mutableStateOf(false) }
    var generationJob by remember { mutableStateOf<Job?>(null) }
    var nextId by remember { mutableStateOf(1L) }

    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        modelLabel = "A copiar modelo..."
        isModelReady = false
        scope.launch {
            val localPath = copyUriToInternalCache(context, uri)
            if (localPath == null) {
                modelLabel = "Falha ao ler ficheiro .gguf"
                return@launch
            }
            modelLabel = "A inicializar motor..."
            val ok = engine.initialize(
                modelPath = localPath,
                nCtx = 2048,
                nThreads = 4
            )
            isModelReady = ok
            modelLabel = if (ok) {
                uri.lastPathSegment?.substringAfterLast('/') ?: "Modelo carregado"
            } else {
                "Erro ao inicializar modelo"
            }
        }
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.text) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    fun sendMessage() {
        val userText = inputText.trim()
        if (userText.isEmpty() || !isModelReady || isGenerating) return

        val promptToSend = buildTranscriptPrompt(
            systemPrompt = systemPrompt,
            messages = messages.toList(),
            latestUserInput = userText
        )

        val userMsgId = nextId++
        val assistantMsgId = nextId++

        messages.add(ChatMessage(id = userMsgId, sender = Sender.USER, text = userText))
        messages.add(
            ChatMessage(
                id = assistantMsgId,
                sender = Sender.ASSISTANT,
                text = "",
                isStreaming = true
            )
        )
        inputText = ""
        isGenerating = true

        generationJob = scope.launch {
            try {
                engine.streamPrompt(
                    prompt = promptToSend,
                    maxTokens = 512,
                    temperature = 0.7f
                ).collect { chunk ->
                    val idx = messages.indexOfFirst { it.id == assistantMsgId }
                    if (idx != -1) {
                        val current = messages[idx]
                        messages[idx] = current.copy(text = current.text + chunk)
                    }
                }
            } finally {
                val idx = messages.indexOfFirst { it.id == assistantMsgId }
                if (idx != -1) {
                    val current = messages[idx]
                    messages[idx] = current.copy(isStreaming = false)
                }
                isGenerating = false
            }
        }
    }

    fun stopGeneration() {
        engine.stop()
        generationJob?.cancel()
        isGenerating = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("GGUF Chat", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = modelLabel,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    OutlinedButton(
                        onClick = { modelPicker.launch(arrayOf("*/*")) },
                        enabled = !isGenerating,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text("Modelo")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.sender == Sender.USER
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            modifier = Modifier.widthIn(max = 320.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = if (isUser) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ) {
                            Text(
                                text = msg.text.ifEmpty { if (msg.isStreaming) "..." else "" },
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            if (isModelReady) "Escreve uma mensagem..."
                            else "Carrega um .gguf primeiro"
                        )
                    },
                    maxLines = 4,
                    enabled = isModelReady && !isGenerating
                )

                if (isGenerating) {
                    Button(
                        onClick = { stopGeneration() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("Parar")
                    }
                } else {
                    Button(
                        onClick = { sendMessage() },
                        enabled = isModelReady && inputText.isNotBlank()
                    ) {
                        Text("Enviar")
                    }
                }
            }
        }
    }
}
