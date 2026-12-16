package com.sunny.pikachu

import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PikachuAI() }
    }
}

private val client = OkHttpClient.Builder()
    .callTimeout(60, TimeUnit.SECONDS)
    .build()

data class ChatMessage(val text: String, val fromUser: Boolean)

@Composable
fun PikachuAI() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("pikachu_settings", Context.MODE_PRIVATE)
    }

    var apiKey by remember {
        mutableStateOf(prefs.getString("gemini_key", "") ?: "")
    }
    var showKeyDialog by remember { mutableStateOf(apiKey.isBlank()) }
    var keyInput by remember { mutableStateOf(apiKey) }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    val messages = remember {
        mutableStateListOf(
            ChatMessage("Hello Sunny! Main Pikachu hoon. Mujhse kuch bhi poochho!", false)
        )
    }
    val scope = rememberCoroutineScope()

    MaterialTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF10121B))
                .padding(16.dp)
        ) {
            Text(
                "⚡ Vishnu AI",
                color = Color.White,
                fontSize = 27.sp,
                fontWeight = FontWeight.Bold
            )
            Text("Your assistant, Pikachu", color = Color.LightGray)

            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages) { item ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = if (item.fromUser) Color(0xFF343B55)
                                else Color(0xFF202638),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            item.text,
                            color = Color.White,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                if (loading) {
                    item {
                        CircularProgressIndicator(color = Color(0xFFFFC928))
                    }
                }
            }

            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Pikachu se kuch poochho...") },
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFFFFC928),
                    unfocusedBorderColor = Color.Gray
                )
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = {
                    keyInput = apiKey
                    showKeyDialog = true
                }) {
                    Text("API Key")
                }

                Button(
                    modifier = Modifier.weight(1f),
                    enabled = !loading && message.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFFC928)
                    ),
                    onClick = {
                        val question = message.trim()
                        message = ""
                        messages.add(ChatMessage(question, true))
                        loading = true

                        scope.launch {
                            try {
                                val answer = askGemini(apiKey, question)
                                messages.add(ChatMessage(answer, false))
                            } catch (e: Exception) {
                                messages.add(
                                    ChatMessage(
                                        "Error: ${e.message ?: "Request failed"}",
                                        false
                                    )
                                )
                            }
                            loading = false
                        }
                    }
                ) {
                    Text("Send", color = Color.Black)
                }
            }
        }
    }

    if (showKeyDialog) {
        AlertDialog(
            onDismissRequest = {
                if (apiKey.isNotBlank()) showKeyDialog = false
            },
            title = { Text("Gemini API Key") },
            text = {
                Column {
                    Text("Apni API key yahan enter karo. Kisi ke saath share mat karna.")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it.trim() },
                        label = { Text("API Key") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    apiKey = keyInput
                    prefs.edit().putString("gemini_key", apiKey).apply()
                    showKeyDialog = false
                }) {
                    Text("Save")
                }
            }
        )
    }
}

private suspend fun askGemini(
    apiKey: String,
    prompt: String
): String = withContext(Dispatchers.IO) {
    require(apiKey.isNotBlank()) {
        "Pehle API Key button se key save karo."
    }

    val bodyJson = JSONObject().put(
        "contents",
        JSONArray().put(
            JSONObject().put(
                "parts",
                JSONArray().put(JSONObject().put("text", prompt))
            )
        )
    )

    val body = bodyJson.toString().toRequestBody(
        "application/json; charset=utf-8".toMediaType()
    )

    val request = Request.Builder()
        .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent")
        .addHeader("x-goog-api-key", apiKey)
        .post(body)
        .build()

    client.newCall(request).execute().use { response ->
        val result = response.body?.string().orEmpty()

        if (!response.isSuccessful) {
            val error = try {
                JSONObject(result)
                    .optJSONObject("error")
                    ?.optString("message")
            } catch (_: Exception) {
                null
            }
            throw Exception(error ?: "HTTP ${response.code}")
        }

        JSONObject(result)
            .optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optString("text")
            ?.takeIf { it.isNotBlank() }
            ?: "Gemini se response nahi mila."
    }
}
