package com.rabbitos3.launcher.ui.memory

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rabbitos3.launcher.data.MemoryItem
import com.rabbitos3.launcher.ui.components.RabbitPrimaryButton
import com.rabbitos3.launcher.ui.components.RabbitSecondaryButton
import com.rabbitos3.launcher.ui.theme.RabbitColors

@Composable
fun MemoryVaultOverlay(
    geminiContext: String,
    memories: List<MemoryItem>,
    onSaveGeminiContext: (String) -> Unit,
    onAddMemory: (String, String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onExportJson: () -> String,
    onImportRaw: (String, (Int) -> Unit) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Gemini Context, 1 = Local Memories
    var profileDraft by remember(geminiContext) { mutableStateOf(geminiContext) }
    var newMemoryText by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var showImportDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(RabbitColors.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(RabbitColors.Orange)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "memory & context",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = RabbitColors.TextPrimary
                        )
                        Text(
                            text = "shared between gemini cloud & offline ai",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = RabbitColors.TextSecondary
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = RabbitColors.SurfaceElevated,
                    border = BorderStroke(1.dp, RabbitColors.BorderStrong),
                    onClick = onClose
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = RabbitColors.Orange,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(18.dp)
                    )
                }
            }

            // Segmented Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TabPill(
                    text = "gemini context",
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    modifier = Modifier.weight(1f)
                )
                TabPill(
                    text = "local vault (${memories.size})",
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(10.dp))

            if (activeTab == 0) {
                // Gemini Personal Context / Saved Info Editor
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = "Paste your Gemini Saved Info (gemini.google.com/saved-info), Gems instructions, personal bio, or ongoing projects. Stored 100% locally and injected into BOTH Gemini & Offline AI.",
                        fontSize = 12.sp,
                        color = RabbitColors.TextSecondary,
                        lineHeight = 17.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = profileDraft,
                        onValueChange = { profileDraft = it },
                        placeholder = {
                            Text(
                                text = "Example:\n- Me llamo...\n- Prefiero respuestas directas y en español\n- Trabajo en...\n- Mi horario / proyectos actuales...",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = RabbitColors.TextMuted
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RabbitColors.Orange,
                            unfocusedBorderColor = RabbitColors.BorderStrong,
                            focusedTextColor = RabbitColors.TextPrimary,
                            unfocusedTextColor = RabbitColors.TextPrimary,
                            focusedContainerColor = RabbitColors.Surface,
                            unfocusedContainerColor = RabbitColors.Surface,
                            cursorColor = RabbitColors.Orange
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RabbitPrimaryButton(
                            text = "save context",
                            onClick = {
                                onSaveGeminiContext(profileDraft)
                                Toast.makeText(context, "Gemini context saved locally", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        RabbitSecondaryButton(
                            text = "import",
                            onClick = { showImportDialog = true },
                            modifier = Modifier.weight(0.6f)
                        )
                        RabbitSecondaryButton(
                            text = "backup",
                            onClick = {
                                val json = onExportJson()
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cb?.setPrimaryClip(ClipData.newPlainText("rabbit_os3_memory", json))
                                Toast.makeText(context, "Memory JSON copied to clipboard", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(0.6f)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                }
            } else {
                // Local Memories List
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newMemoryText,
                            onValueChange = { newMemoryText = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "Add a fact to local memory...",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = RabbitColors.TextMuted
                                )
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = RabbitColors.Orange,
                                unfocusedBorderColor = RabbitColors.Border,
                                focusedTextColor = RabbitColors.TextPrimary,
                                unfocusedTextColor = RabbitColors.TextPrimary,
                                focusedContainerColor = RabbitColors.Surface,
                                unfocusedContainerColor = RabbitColors.Surface,
                                cursorColor = RabbitColors.Orange
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            modifier = Modifier.size(52.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = RabbitColors.Orange,
                            onClick = {
                                if (newMemoryText.isNotBlank()) {
                                    onAddMemory(newMemoryText.trim(), "general")
                                    newMemoryText = ""
                                }
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Add",
                                    tint = RabbitColors.Black
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    if (memories.size > 4) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "Filter memories...",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = RabbitColors.TextMuted
                                )
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = RabbitColors.BorderStrong,
                                unfocusedBorderColor = RabbitColors.Border,
                                focusedTextColor = RabbitColors.TextPrimary,
                                unfocusedTextColor = RabbitColors.TextPrimary,
                                focusedContainerColor = RabbitColors.Surface,
                                unfocusedContainerColor = RabbitColors.Surface
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    val filtered = remember(memories, searchQuery) {
                        if (searchQuery.isBlank()) memories
                        else memories.filter { it.fact.contains(searchQuery, ignoreCase = true) }
                    }

                    if (filtered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "no memories stored yet.\nsay \"recuerda que...\" or add facts above.",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = RabbitColors.TextMuted
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filtered, key = { it.id }) { mem ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = RabbitColors.Surface,
                                    border = BorderStroke(1.dp, RabbitColors.Border)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = mem.fact,
                                                color = RabbitColors.TextPrimary,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "${mem.category} · via ${mem.source}",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                color = RabbitColors.TextMuted
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete",
                                            tint = RabbitColors.TextSecondary,
                                            modifier = Modifier
                                                .padding(start = 8.dp)
                                                .size(20.dp)
                                                .clickable { onDeleteMemory(mem.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RabbitSecondaryButton(
                            text = "import bulk / json",
                            onClick = { showImportDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                        RabbitSecondaryButton(
                            text = "copy json backup",
                            onClick = {
                                val json = onExportJson()
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cb?.setPrimaryClip(ClipData.newPlainText("rabbit_os3_memory", json))
                                Toast.makeText(context, "Memory backup copied!", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        var pasteText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = RabbitColors.Surface,
            titleContentColor = RabbitColors.TextPrimary,
            textContentColor = RabbitColors.TextSecondary,
            title = {
                Text(
                    text = "import memories or json",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            },
            text = {
                Column {
                    Text(
                        text = "Paste a JSON backup OR a bullet list copied from Gemini Saved Info (one fact per line):",
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        minLines = 5,
                        maxLines = 8,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = RabbitColors.Orange,
                            unfocusedBorderColor = RabbitColors.BorderStrong,
                            focusedTextColor = RabbitColors.TextPrimary,
                            unfocusedTextColor = RabbitColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                RabbitPrimaryButton(
                    text = "import",
                    onClick = {
                        onImportRaw(pasteText) { count ->
                            Toast.makeText(context, "Imported $count items locally", Toast.LENGTH_SHORT).show()
                        }
                        showImportDialog = false
                    }
                )
            },
            dismissButton = {
                RabbitSecondaryButton(
                    text = "cancel",
                    onClick = { showImportDialog = false }
                )
            }
        )
    }
}

@Composable
private fun TabPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.height(38.dp),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) RabbitColors.Orange else RabbitColors.Surface,
        border = BorderStroke(1.dp, if (selected) RabbitColors.Orange else RabbitColors.Border),
        onClick = onClick
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text.lowercase(),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) RabbitColors.Black else RabbitColors.TextSecondary
            )
        }
    }
}
