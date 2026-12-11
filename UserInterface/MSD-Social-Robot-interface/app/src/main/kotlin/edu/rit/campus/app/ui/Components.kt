package edu.rit.campus.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import edu.rit.campus.core.Section

val Section.title: String get() = when(this) {
    Section.CALENDAR -> "Calendar"; Section.HOME -> "Home"; Section.MAP -> "Campus Map"; Section.DINING -> "Dining"
    Section.SHUTTLES -> "Shuttles"; Section.DIRECTORY -> "Directory"
    Section.CAMPUS_LIFE -> "Campus Life"; Section.ASSISTANT -> "Ask the Assistant"
}
val Section.shortTitle: String get() = when(this) { Section.MAP -> "Map"; Section.ASSISTANT -> "Assistant"; else -> title }
val Section.icon: ImageVector get() = when(this) {
    Section.CALENDAR -> Icons.Outlined.Event; Section.HOME -> Icons.Outlined.Home; Section.MAP -> Icons.Outlined.Map
    Section.DINING -> Icons.Outlined.Restaurant; Section.SHUTTLES -> Icons.Outlined.DirectionsBus
    Section.DIRECTORY -> Icons.Outlined.Search; Section.CAMPUS_LIFE -> Icons.Outlined.Groups
    Section.ASSISTANT -> Icons.AutoMirrored.Outlined.Chat
}
val Section.accent: Color get() = when(this) {
    Section.MAP -> Navy; Section.DINING -> Orange; Section.SHUTTLES -> Teal
    Section.DIRECTORY -> Color(0xFF555E94); Section.CAMPUS_LIFE -> Plum; else -> Ink
}
val Section.description: String get() = when(this) {
    Section.CALENDAR -> "Events and important dates"
    Section.MAP -> "Get to know your campus"
    Section.DINING -> "Find your next coffee or bite"
    Section.SHUTTLES -> "Explore routes and stops"
    Section.DIRECTORY -> "Find a place by name"
    Section.CAMPUS_LIFE -> "Discover more at RIT"
    Section.ASSISTANT -> "Start with a question"
    else -> "Welcome to RIT"
}

@Composable
fun Eyebrow(text: String, color: Color = Orange) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = color, letterSpacing = 1.6.sp)
}
@Composable
fun ScreenHeading(section: Section, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(section.title, style = MaterialTheme.typography.headlineLarge)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Muted)
    }
}
@Composable
fun Notice(text: String, modifier: Modifier = Modifier, color: Color = Navy) {
    Row(modifier.fillMaxWidth().background(color.copy(alpha = .065f), RoundedCornerShape(14.dp)).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Outlined.Info, null, tint = color, modifier = Modifier.size(21.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}
@Composable
fun Badge(text: String, color: Color = Teal) {
    Text(text, modifier = Modifier.background(color.copy(alpha = .085f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
        color = color, style = MaterialTheme.typography.labelMedium)
}
@Composable
fun SurfaceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, color = Color.White, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
@Composable
fun EmptyResult(title: String, detail: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Outlined.SearchOff, null, Modifier.size(36.dp), tint = Muted)
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(detail, color = Muted)
        if(action != null) OutlinedButton(onClick = onAction) { Text(action) }
    }
}
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 54.dp), shape = RoundedCornerShape(12.dp)) { Text(text) }
}
