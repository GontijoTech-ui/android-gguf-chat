package com.gontijotech.ggufchat.data

enum class Sender {
    USER,
    ASSISTANT,
    SYSTEM
}

data class ChatMessage(
    val id: Long,
    val sender: Sender,
    val text: String,
    val isStreaming: Boolean = false
)
