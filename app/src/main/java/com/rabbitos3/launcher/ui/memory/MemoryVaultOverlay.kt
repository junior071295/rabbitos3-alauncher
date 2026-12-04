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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rabbitos3.launcher.data.KnowledgeItem
import com.rabbitos3.launcher.data.MemoryItem
import com.rabbitos3.launcher.data.ThoughtItem
import com.rabbitos3.launcher.ui.components.ExpressivePrimaryButton
import com.rabbitos3.launcher.ui.components.ExpressiveTonalButton
import com.rabbitos3.launcher.ui.components.safeImeAndBottomCutoutPadding
import com.rabbitos3.launcher.ui.components.safeTopAndCutoutPadding

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryVaultOverlay(
    activeContext: String,
    geminiContext: String,
    livingPortrait: String,
    dailyAdvice: String,
    thoughts: List<ThoughtItem>,
    memories: List<MemoryItem>,
    knowledge: List<KnowledgeItem>,
    anticipatedTopics: List<String>,
    studyTopics: String,
    isDistillingKnowledge: Boolean,
    isOnline: Boolean,
    onClearActiveContext: () -> Unit,
    onSaveGeminiContext: (String) -> Unit,
    onAddThought: (String, String) -> Unit,
    onToggleThoughtDone: (Long, Boolean) -> Unit,
    onDeleteThought: (Long) -> Unit,
    onRefreshAdvice: ((String?) -> Unit) -> Unit,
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
    var activeTab by remember { mutableIntStateOf(0) } // 0=Mente/Pensamientos, 1=Offline, 2=Memoria, 3=Gemini
    var profileDraft by remember(geminiContext) { mutableStateOf(geminiContext) }
    var newThoughtText by remember { mutableStateOf("") }
    var newThoughtType by remember { mutableStateOf("idea") }
    var newMemoryText by remember { mutableStateOf("") }
    var topicsDraft by remember(studyTopics) { mutableStateOf(studyTopics) }
    var showImportDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .safeTopAndCutoutPadding()
            .safeImeAndBottomCutoutPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Expressive Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mente de Justin",
                        style = MaterialTheme.typography.headlineSmall,
                        color = cs.onBackground
                    )
                    Text(
                        text = "Contexto vivo, ideas organizadas y saber offline",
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

            // 4 Material 3 Expressive Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VaultTabPill("Ideas", activeTab == 0, { activeTab = 0 }, Modifier.weight(1f))
                VaultTabPill("Web (${knowledge.size})", activeTab == 1, { activeTab = 1 }, Modifier.weight(1.1f))
                VaultTabPill("Mem (${memories.size})", activeTab == 2, { activeTab = 2 }, Modifier.weight(1.1f))
                VaultTabPill("Gemini", activeTab == 3, { activeTab = 3 }, Modifier.weight(0.95f))
            }

            Spacer(Modifier.height(10.dp))

            when (activeTab) {
                0 -> {
                    // Tab 0: Active Chat Context + Advice + Living Portrait + Organized Thoughts
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Rolling Natural Chat Context Card
                        if (activeContext.isNotBlank()) {
                            item(key = "active_context") {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(22.dp),
                                    color = cs.secondaryContainer
                                ) {
                                    Column(modifier = Modifier.padding(15.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Rounded.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = cs.onSecondaryContainer,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "Contexto activo del chat",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = cs.onSecondaryContainer
                                                )
                                            }
                                            Surface(
                                                shape = CircleShape,
                                                color = cs.surface.copy(alpha = 0.65f),
                                                onClick = {
                                                    onClearActiveContext()
                                                    Toast.makeText(context, "Hilo de contexto reiniciado", Toast.LENGTH_SHORT).show()
                                                }
                                            ) {
                                                Text(
                                                    text = "Reiniciar hilo",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = cs.onSurface,
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = activeContext,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontSize = 12.sp,
                                            color = cs.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }

                        // Personalized Advice Card
                        item(key = "advice") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = cs.primaryContainer
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.Lightbulb,
                                                contentDescription = null,
                                                tint = cs.onPrimaryContainer,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "Consejo de Justin",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = cs.onPrimaryContainer
                                            )
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = cs.primary,
                                            onClick = {
                                                onRefreshAdvice { err ->
                                                    val msg = err ?: "Consejo actualizado"
                                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Refresh,
                                                    contentDescription = "Actualizar consejo",
                                                    tint = cs.onPrimary,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = "Nuevo",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = cs.onPrimary
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = dailyAdvice.ifBlank {
                                            "Platica conmigo sobre tus metas, dudas o pendientes y aquí te daré consejos personalizados basados en lo que voy conociendo de ti."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cs.onPrimaryContainer
                                    )
                                }
                            }
                        }

                        // Living Portrait of User
                        if (livingPortrait.isNotBlank()) {
                            item(key = "portrait") {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(22.dp),
                                    color = cs.surfaceContainerLow
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.Person,
                                                contentDescription = null,
                                                tint = cs.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = "Lo que Justin conoce de ti",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = cs.primary
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = livingPortrait,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontSize = 13.sp,
                                            color = cs.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        // Quick Add Thought Form
                        item(key = "add_thought") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                color = cs.surfaceContainerLow
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(
                                            "idea" to "Idea",
                                            "goal" to "Meta",
                                            "task" to "Pendiente",
                                            "reflection" to "Reflexión"
                                        ).forEach { (id, label) ->
                                            val sel = newThoughtType == id
                                            Surface(
                                                shape = CircleShape,
                                                color = if (sel) cs.secondaryContainer else cs.surfaceContainerHigh,
                                                onClick = { newThoughtType = id }
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (sel) cs.onSecondaryContainer else cs.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = newThoughtText,
                                            onValueChange = { newThoughtText = it },
                                            singleLine = true,
                                            shape = RoundedCornerShape(18.dp),
                                            placeholder = { Text("Anota una idea, meta o pendiente...", fontSize = 12.sp) },
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            modifier = Modifier.size(48.dp),
                                            shape = CircleShape,
                                            color = cs.primary,
                                            onClick = {
                                                if (newThoughtText.isNotBlank()) {
                                                    onAddThought(newThoughtType, newThoughtText.trim())
                                                    newThoughtText = ""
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
                                }
                            }
                        }

                        if (thoughts.isEmpty()) {
                            item(key = "empty_thoughts") {
                                Text(
                                    text = "Justin organizará aquí automáticamente tus metas, ideas y pendientes conforme platiquen.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 18.dp, horizontal = 8.dp)
                                )
                            }
                        } else {
                            items(thoughts, key = { it.id }) { thought ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    color = cs.surfaceContainerLow
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (thought.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                            contentDescription = "Completar",
                                            tint = if (thought.done) cs.tertiary else cs.primary,
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clickable { onToggleThoughtDone(thought.id, !thought.done) }
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            val typeLabel = when (thought.type) {
                                                "goal" -> "META"
                                                "task" -> "PENDIENTE"
                                                "reflection" -> "REFLEXIÓN"
                                                else -> "IDEA"
                                            }
                                            Text(
                                                text = typeLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = cs.primary
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = thought.content,
                                                style = MaterialTheme.typography.bodyMedium,
                                                textDecoration = if (thought.done) TextDecoration.LineThrough else TextDecoration.None,
                                                color = if (thought.done) cs.onSurfaceVariant else cs.onSurface
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Borrar",
                                            tint = cs.onSurfaceVariant,
                                            modifier = Modifier
                                                .padding(start = 8.dp)
                                                .size(20.dp)
                                                .clickable { onDeleteThought(thought.id) }
                                        )
                                    }
                                }
                            }
                        }

                        item { Spacer(Modifier.height(14.dp)) }
                    }
                }

                1 -> {
                    // Tab 1: Proactive Web Research & Offline Knowledge Base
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
                                        text = "Investigación web anticipada",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = cs.onTertiaryContainer
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Justin investiga en Google Search los temas de los que hablan (y tus intereses) mientras está online, guardando fichas listas para usar sin internet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 12.sp,
                                    color = cs.onTertiaryContainer.copy(alpha = 0.85f)
                                )

                                if (anticipatedTopics.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = "En cola para investigar:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onTertiaryContainer
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        anticipatedTopics.take(5).forEach { t ->
                                            Surface(
                                                shape = CircleShape,
                                                color = cs.surfaceContainerHigh
                                            ) {
                                                Text(
                                                    text = t,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = cs.onSurface,
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = topicsDraft,
                                    onValueChange = { topicsDraft = it },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    placeholder = { Text("Temas base: noticias, tecnología, salud...", fontSize = 12.sp) },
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
                                                val msg = err ?: "Justin investigó y guardó $saved fichas nuevas"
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
                                                text = "Investigando en la web...",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = cs.onSurface
                                            )
                                        } else {
                                            Text(
                                                text = if (isOnline) "Investigar ahora en la web" else "Conéctate a Wi-Fi para investigar",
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
                                    text = "Aún no hay fichas offline.\nPlatica online con Justin o pulsa \"Investigar ahora\".",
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
                        Spacer(Modifier.height(10.dp))
                    }
                }

                2 -> {
                    // Tab 2: Personal Memories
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
                                placeholder = { Text("Agregar dato personal...", fontSize = 13.sp) },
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
                                    text = "Justin aprenderá hechos sobre ti automáticamente en cada conversación.",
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
                        Spacer(Modifier.height(10.dp))
                    }
                }

                else -> {
                    // Tab 3: Gemini Personal Context + Backup/Import
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = "Pega tu Saved Info de Gemini (gemini.google.com/saved-info) o instrucciones personales. Justin lo combina con lo que aprende de ti cada día.",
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
                                    text = "Ejemplo:\n- Me llamo...\n- Prefiero respuestas directas y consejos honestos\n- Mis proyectos principales son...",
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
                                    Toast.makeText(context, "Contexto guardado", Toast.LENGTH_SHORT).show()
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
                                    cb?.setPrimaryClip(ClipData.newPlainText("justin_mind_backup", json))
                                    Toast.makeText(context, "Backup JSON copiado", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(0.75f)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        var pasteText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Importar respaldo o lista", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    Text(
                        text = "Pega un respaldo JSON de Justin o líneas copiadas de Gemini Saved Info:",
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
        modifier = modifier.height(38.dp),
        shape = CircleShape,
        color = if (selected) cs.primary else cs.surfaceContainerHigh,
        onClick = onClick
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 6.dp)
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
