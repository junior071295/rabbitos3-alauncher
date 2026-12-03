package com.rabbitos3.launcher.ui.memory

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rabbitos3.launcher.data.KnowledgeItem
import com.rabbitos3.launcher.data.MemoryItem
import com.rabbitos3.launcher.ui.components.ExpressivePrimaryButton
import com.rabbitos3.launcher.ui.components.ExpressiveTonalButton
import com.rabbitos3.launcher.ui.components.safeBottomAndCutoutPadding
import com.rabbitos3.launcher.ui.components.safeTopAndCutoutPadding

@Composable
fun MemoryVaultOverlay(
    geminiContext: String,
    memories: List<MemoryItem>,
    knowledge: List<KnowledgeItem>,
    studyTopics: String,
    isDistillingKnowledge: Boolean,
    isOnline: Boolean,
    onSaveGeminiContext: (String) -> Unit,
    onAddMemory: (String, String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onDeleteKnowledge: (Long) -> Unit,
    onStudyTopicsNow: (String, (Int, String?) -> Unit) -> Unit,
    onExportJson: () -> String,
    onImportRaw: (String, (Int) -> Unit) -> Unit,
    onClose: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var activeTab by remember { mutableIntStateOf(0) } // 0=Gemini Context, 1=Memories, 2=Offline Knowledge
    var profileDraft by remember(geminiContext) { mutableStateOf(geminiContext) }
    var newMemoryText by remember { mutableStateOf("") }
    var topicsDraft by remember(studyTopics) { mutableStateOf(studyTopics) }
    var showImportDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .safeTopAndCutoutPadding()
            .safeBottomAndCutoutPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Expressive Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Memoria de Justin",
                        style = MaterialTheme.typography.headlineSmall,
                        color = cs.onBackground
                    )
                    Text(
                        text = "Contexto personal + conocimiento general offline",
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp,
                        color = cs.onSurfaceVariant
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = cs.surfaceContainerHigh,
                    onClick = onClose
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cerrar",
                        tint = cs.onSurface,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(20.dp)
                    )
                }
            }

            // 3 Material 3 Expressive Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VaultTabPill(
                    text = "Gemini",
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    modifier = Modifier.weight(1f)
                )
                VaultTabPill(
                    text = "Memoria (${memories.size})",
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    modifier = Modifier.weight(1f)
                )
                VaultTabPill(
                    text = "Offline (${knowledge.size})",
                    selected = activeTab == 2,
                    onClick = { activeTab = 2 },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))

            when (activeTab) {
                0 -> {
                    // Tab 0: Gemini Personal Context / Saved Info
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = "Pega tu Saved Info de Gemini (gemini.google.com/saved-info), instrucciones de tus Gems o tu perfil personal. Justin lo guarda en local y lo usa tanto online como offline.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = profileDraft,
                            onValueChange = { profileDraft = it },
                            shape = RoundedCornerShape(20.dp),
                            placeholder = {
                                Text(
                                    text = "Ejemplo:\n- Me llamo...\n- Prefiero respuestas directas y en español\n- Trabajo en...\n- Proyectos e intereses...",
                                    fontSize = 13.sp
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExpressivePrimaryButton(
                                text = "Guardar",
                                onClick = {
                                    onSaveGeminiContext(profileDraft)
                                    Toast.makeText(context, "Contexto guardado en local", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f)
                            )
                            ExpressiveTonalButton(
                                text = "Importar",
                                onClick = { showImportDialog = true },
                                modifier = Modifier.weight(0.75f)
                            )
                            ExpressiveTonalButton(
                                text = "Backup",
                                onClick = {
                                    val json = onExportJson()
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cb?.setPrimaryClip(ClipData.newPlainText("justin_memory", json))
                                    Toast.makeText(context, "Backup JSON copiado", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(0.75f)
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }

                1 -> {
                    // Tab 1: Personal Local Memories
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
                                shape = RoundedCornerShape(20.dp),
                                placeholder = { Text("Agregar recuerdo personal...", fontSize = 13.sp) },
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                modifier = Modifier.size(52.dp),
                                shape = CircleShape,
                                color = cs.primary,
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
                                        contentDescription = "Agregar",
                                        tint = cs.onPrimary
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        if (memories.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Aún no hay recuerdos personales.\nDi \"recuerda que...\" o agrégalos arriba.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(memories, key = { it.id }) { mem ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(20.dp),
                                        color = cs.surfaceContainerLow
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = mem.fact,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = cs.onSurface
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = "${mem.category} · vía ${mem.source}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = cs.onSurfaceVariant
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Borrar",
                                                tint = cs.onSurfaceVariant,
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
                        Spacer(Modifier.height(12.dp))
                    }
                }

                else -> {
                    // Tab 2: Online-to-Offline Auto-Learned General Knowledge Base (Offline RAG!)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 16.dp)
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            color = cs.tertiaryContainer.copy(alpha = 0.55f)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = cs.onTertiaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Auto-aprendizaje para modo Offline",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = cs.onTertiaryContainer
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Justin guarda automáticamente datos generales útiles cuando platicas online con Gemini, y aquí puedes estudiar temas nuevos en Wi-Fi para consultarlos sin internet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 12.sp,
                                    color = cs.onTertiaryContainer.copy(alpha = 0.85f)
                                )
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = topicsDraft,
                                    onValueChange = { topicsDraft = it },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    placeholder = { Text("Temas: noticias, ciencia, programación...", fontSize = 12.sp) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp),
                                    shape = CircleShape,
                                    color = if (isOnline && !isDistillingKnowledge) cs.tertiary else cs.surfaceContainerHighest,
                                    onClick = {
                                        if (!isDistillingKnowledge) {
                                            onStudyTopicsNow(topicsDraft) { saved, err ->
                                                val msg = err ?: "Justin aprendió $saved notas nuevas para offline"
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        if (isDistillingKnowledge) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = cs.onSurface
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "Estudiando con Gemini...",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = cs.onSurface
                                            )
                                        } else {
                                            Text(
                                                text = if (isOnline) "Aprender temas ahora (Wi-Fi)" else "Conéctate a Wi-Fi para estudiar",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isOnline) cs.onTertiary else cs.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        if (knowledge.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Sin fichas de conocimiento offline todavía.\nPlatica online con Gemini o pulsa \"Aprender temas ahora\".",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(knowledge, key = { it.id }) { item ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(20.dp),
                                        color = cs.surfaceContainerLow
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = cs.tertiaryContainer,
                                                    modifier = Modifier.padding(bottom = 5.dp)
                                                ) {
                                                    Text(
                                                        text = item.topic,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = cs.onTertiaryContainer,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                                Text(
                                                    text = item.summary,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = cs.onSurface
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Borrar",
                                                tint = cs.onSurfaceVariant,
                                                modifier = Modifier
                                                    .padding(start = 8.dp)
                                                    .size(20.dp)
                                                    .clickable { onDeleteKnowledge(item.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        var pasteText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Importar memoria o JSON", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text(
                        text = "Pega un respaldo JSON de Justin o una lista copiada de Gemini Saved Info:",
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        minLines = 5,
                        maxLines = 8,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                ExpressivePrimaryButton(
                    text = "Importar",
                    onClick = {
                        onImportRaw(pasteText) { count ->
                            Toast.makeText(context, "Importados $count elementos", Toast.LENGTH_SHORT).show()
                        }
                        showImportDialog = false
                    }
                )
            },
            dismissButton = {
                ExpressiveTonalButton(
                    text = "Cancelar",
                    onClick = { showImportDialog = false }
                )
            }
        )
    }
}

@Composable
private fun VaultTabPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.height(40.dp),
        shape = CircleShape,
        color = if (selected) cs.primary else cs.surfaceContainerHigh,
        onClick = onClick
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
