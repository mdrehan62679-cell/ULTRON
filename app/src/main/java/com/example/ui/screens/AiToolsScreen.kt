package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.agent.AiTool
import com.example.agent.AiToolsCatalog
import com.example.ui.theme.DimSlate
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HoloCyanContainer
import com.example.ui.theme.HoloOutline
import com.example.ui.theme.HoloSurface
import com.example.ui.theme.IceWhite
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SteelBlue

/** AI Tools hub: every tool from the productivity chart, grouped by category, one tap to open signed in. */
@Composable
fun AiToolsScreen(onResult: (String) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }

    val filtered = AiToolsCatalog.tools.filter { t ->
        (category == null || t.category == category) &&
            (query.isBlank() || t.name.contains(query, true) || t.category.contains(query, true) ||
                t.aliases.any { it.contains(query, true) })
    }
    val grouped = filtered.groupBy { it.category }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.padding(top = 12.dp))
        Text("AI Tools", style = MaterialTheme.typography.headlineSmall, color = IceWhite, fontWeight = FontWeight.Bold)
        Text(
            "${AiToolsCatalog.tools.size} tools. Tap to open in Chrome — pehli baar 'Continue with Google' dabaiye, phir login yaad rahega. Ya bolo: \"Ultron, Gamma kholo\".",
            style = MaterialTheme.typography.bodySmall,
            color = SteelBlue
        )
        Spacer(Modifier.padding(top = 10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Search tools…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = HoloCyan,
                unfocusedBorderColor = HoloOutline,
                focusedTextColor = IceWhite,
                unfocusedTextColor = IceWhite
            ),
            modifier = Modifier.fillMaxWidth().testTag("ai_tools_search")
        )
        Spacer(Modifier.padding(top = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = category == null,
                    onClick = { category = null },
                    label = { Text("All") },
                    colors = chipColors()
                )
            }
            items(AiToolsCatalog.categories) { c ->
                FilterChip(
                    selected = category == c,
                    onClick = { category = if (category == c) null else c },
                    label = { Text(c.removePrefix("AI ")) },
                    colors = chipColors()
                )
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (filtered.isEmpty()) {
                item { Text("Koi tool nahi mila, Boss.", color = SteelBlue) }
            }
            grouped.forEach { (cat, list) ->
                item(key = "h_$cat") {
                    Text(
                        cat,
                        style = MaterialTheme.typography.titleSmall,
                        color = HoloCyan,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(list, key = { it.name }) { tool ->
                    ToolRow(tool) { onResult(AiToolsCatalog.open(context, tool)) }
                }
            }
        }
    }
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = HoloCyanContainer,
    selectedLabelColor = HoloCyan,
    labelColor = SteelBlue
)

@Composable
private fun ToolRow(tool: AiTool, onOpen: () -> Unit) {
    Surface(
        color = HoloSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, HoloOutline),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(tool.name, color = IceWhite, style = MaterialTheme.typography.bodyLarge)
                Text(
                    tool.url.removePrefix("https://").removePrefix("www.").substringBefore("?"),
                    color = DimSlate,
                    style = MaterialTheme.typography.labelSmall
                )
                tool.ultronNative?.let {
                    Text("ULTRON: $it", color = SignalEmerald, style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open ${tool.name}", tint = HoloCyan)
        }
    }
}
