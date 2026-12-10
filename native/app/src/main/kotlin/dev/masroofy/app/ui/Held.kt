package dev.masroofy.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * «حاجات معايا»: حاجات شايلها لناس تانية (مش فلوسك ومش ديون).
 * محفوظة في إعدادات التطبيق بمفتاح واحد، كل حاجة في سطر: الاسم \t لمين \t ملاحظة.
 */
internal const val HELD_KEY = "held_items"

internal data class HeldItem(val name: String, val owner: String, val note: String)

internal fun heldItems(settings: Map<String, String>): List<HeldItem> =
    (settings[HELD_KEY] ?: "").split("\n").filter { it.isNotBlank() }.map { line ->
        val p = line.split("\t")
        HeldItem(p.getOrElse(0) { "" }, p.getOrElse(1) { "" }, p.getOrElse(2) { "" })
    }

internal fun heldCount(settings: Map<String, String>): Int = heldItems(settings).size

private fun encode(items: List<HeldItem>): String = items.joinToString("\n") { it.name + "\t" + it.owner + "\t" + it.note }

@Composable fun HeldScreen(env: Env, onBack: () -> Unit) {
    val items = heldItems(env.settings)
    var add by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onBack) { Icon(Icons.Filled.ArrowBack, "رجوع") }
            Text("حاجات معايا", style = MaterialTheme.typography.headlineSmall)
        }
        Text("الحاجات اللي شايلها لناس تانية. مش فلوسك ومش ديون عليك.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button({ add = true }, Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
            Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp))
            Text("أضف حاجة", style = MaterialTheme.typography.titleMedium)
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (items.isEmpty()) {
                item { Text("مفيش حاجات لسه. دوس «أضف حاجة» واكتب اسمها ولمين.", style = MaterialTheme.typography.bodyLarge) }
            }
            items(items.size) { i ->
                val it = items[i]
                Card(colors = CardDefaults.cardColors(containerColor = Ink.toolBg)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(it.name.ifBlank { "حاجة" }, style = MaterialTheme.typography.titleLarge)
                            if (it.owner.isNotBlank()) Text("عندي لـ " + it.owner, style = MaterialTheme.typography.bodyLarge, color = Ink.tool)
                            if (it.note.isNotBlank()) Text(it.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ env.run { env.repo.putSetting(HELD_KEY, encode(items.filterIndexed { j, _ -> j != i })) } }) {
                            Icon(Icons.Filled.Delete, "مسح", tint = Ink.expense)
                        }
                    }
                }
            }
        }
    }

    if (add) HeldDialog(onDismiss = { add = false }) { name, owner, note ->
        env.run("تم الحفظ") { env.repo.putSetting(HELD_KEY, encode(items + HeldItem(name, owner, note))) }
        add = false
    }
}

@Composable private fun HeldDialog(onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var owner by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("حاجة جديدة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("اسم الحاجة") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(owner, { owner = it }, label = { Text("لمين؟ (اسم الشخص)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("ملاحظة (اختياري)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button({ if (name.isNotBlank()) onSave(name.trim(), owner.trim(), note.trim()) }, enabled = name.isNotBlank()) { Text("احفظ") } },
        dismissButton = { TextButton(onDismiss) { Text("إلغاء") } }
    )
}

/** قسم واحد للأمانات والديون: الديون والأمانات والجمعيات وحاجات معايا — كلها جوه قسم واحد. */
@Composable fun AssetsHubScreen(env: Env, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val l = env.ledger
    val held = heldItems(env.settings).size
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onBack) { Icon(Icons.Filled.ArrowBack, "رجوع") }
            Text("الأمانات والديون", style = MaterialTheme.typography.headlineSmall)
        }
        Text("كل اللي ليك وكل اللي عليك وكل اللي شايله لناس، في مكان واحد.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        GroupCard(Ink.transferBg) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { onOpen("debts") }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("الديون", style = MaterialTheme.typography.titleLarge)
                    Text("ليا ${fmt(l.owedToMe())} · عليّا ${fmt(l.iOwe())}", style = MaterialTheme.typography.bodyMedium, color = Ink.expense)
                }
                Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { onOpen("trusts") }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("الأمانات", style = MaterialTheme.typography.titleLarge)
                    Text("عندي ${fmt(l.trustLeftTotal())} · عند غيري ${fmt(l.trustAsideTotal())}", style = MaterialTheme.typography.bodyMedium, color = Ink.transfer)
                }
                Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { onOpen("jams") }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("الجمعيات", style = MaterialTheme.typography.titleLarge)
                    Text("${fmt(l.jamsNet)} ج.م", style = MaterialTheme.typography.bodyMedium, color = if (l.jamsNet < 0) Ink.expense else Ink.income)
                }
                Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { onOpen("held") }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("حاجات معايا", style = MaterialTheme.typography.titleLarge)
                    Text(if (held == 0) "حاجات شايلها لناس تانية" else "$held حاجة شايلها لناس تانية", style = MaterialTheme.typography.bodyMedium, color = Ink.tool)
                }
                Icon(Icons.Filled.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
