package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.glass.Ink
import com.example.ui.glass.glass

/** Everything that is not needed every day, as a small grid. */
@Composable
fun WorkspaceScreen(items: List<Pair<String, () -> Unit>>) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (label, open) ->
                    Text(
                        label, color = Ink, fontSize = 13.sp, textAlign = TextAlign.Center, minLines = 2,
                        modifier = Modifier.weight(1f).testTag("workspace_$label").glass(RoundedCornerShape(18.dp))
                            .clickable(onClick = open).padding(horizontal = 6.dp, vertical = 18.dp)
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
