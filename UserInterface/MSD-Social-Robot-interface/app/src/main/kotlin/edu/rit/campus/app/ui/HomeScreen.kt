package edu.rit.campus.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import edu.rit.campus.core.Section

@Composable
fun HomeScreen(onNavigate: (Section) -> Unit, onAsk: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth >= 1100.dp) 4 else if (maxWidth >= 850.dp) 3 else if (maxWidth >= 480.dp) 2 else 1
        LazyVerticalGrid(GridCells.Fixed(columns), contentPadding = PaddingValues(horizontal = 28.dp, vertical = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Eyebrow("YOUR CAMPUS, WITH A LITTLE HELP")
                    Text("Welcome to RIT.", style = MaterialTheme.typography.displaySmall)
                    Text("What can we help you find?", style = MaterialTheme.typography.titleLarge, color = Muted)
                }
            }
            items(listOf(Section.MAP, Section.DINING, Section.SHUTTLES, Section.DIRECTORY, Section.CAMPUS_LIFE, Section.CALENDAR, Section.ASSISTANT), span = { GridItemSpan(if (it == Section.ASSISTANT && columns == 4) 2 else 1) }) { section ->
                val dark = section == Section.ASSISTANT
                Surface(onClick = { onNavigate(section) }, shape = RoundedCornerShape(22.dp),
                    color = if(dark) Ink else Color.White, border = if(dark) null else BorderStroke(1.dp, Line)) {
                    Column(Modifier.heightIn(min = 163.dp).padding(24.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.background(if(dark) Color.White.copy(alpha=.12f) else section.accent.copy(alpha=.09f), RoundedCornerShape(13.dp)).padding(11.dp)) {
                                Icon(section.icon, null, tint = if(dark) Color.White else section.accent, modifier = Modifier.size(28.dp))
                            }
                            Spacer(Modifier.weight(1f))
                        }
                        Text(section.title, style = MaterialTheme.typography.titleLarge, color = if(dark) Color.White else Ink)
                        Text(section.description, style = MaterialTheme.typography.bodyMedium, color = if(dark) Color(0xFFCCD5DE) else Muted)
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(onClick = { onAsk("Where is the library?") }, color = Color(0xFFFFEEE3), shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.AutoAwesome, null, tint = Orange)
                        Text("Not sure where to start?", fontWeight = FontWeight.SemiBold)
                        Text("Try “Where is the library?”", color = Orange, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
