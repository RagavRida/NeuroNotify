package com.neuronotify.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.neuronotify.data.model.UserMode
import com.neuronotify.ui.theme.*
import com.neuronotify.ui.viewmodel.ModesViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModesScreen(
    viewModel: ModesViewModel = hiltViewModel()
) {
    val currentMode by viewModel.currentMode.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = { 
                Text(
                    "AI Modes",
                    fontWeight = FontWeight.SemiBold
                ) 
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "Select how NeuroNotify should behave",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            items(modes) { mode ->
                ModeCard(
                    mode = mode,
                    isSelected = currentMode == mode.mode,
                    onClick = { viewModel.setMode(mode.mode) }
                )
            }
        }
    }
}

@Composable
private fun ModeCard(
    mode: ModeInfo,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) mode.color.copy(alpha = 0.2f) 
                            else MaterialTheme.colorScheme.surface
        ),
        border = if (isSelected) CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(mode.color)
        ) else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(mode.color.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = mode.icon,
                    contentDescription = null,
                    tint = mode.color,
                    modifier = Modifier.size(24.dp)
                )
            }
            
            Spacer(modifier = Modifier.width(16.dp))
            
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = mode.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = mode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
            }
            
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Selected",
                    tint = mode.color,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

private data class ModeInfo(
    val mode: UserMode,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val color: androidx.compose.ui.graphics.Color
)

private val modes = listOf(
    ModeInfo(
        mode = UserMode.NORMAL,
        title = "Normal",
        description = "AI decides based on context and learning",
        icon = Icons.Default.Notifications,
        color = ModeNormal
    ),
    ModeInfo(
        mode = UserMode.DEEP_FOCUS,
        title = "Deep Focus",
        description = "Only critical notifications get through",
        icon = Icons.Default.CenterFocusStrong,
        color = ModeDeepFocus
    ),
    ModeInfo(
        mode = UserMode.STUDY,
        title = "Study",
        description = "Educational apps and reminders only",
        icon = Icons.Default.School,
        color = ModeStudy
    ),
    ModeInfo(
        mode = UserMode.SLEEP,
        title = "Sleep",
        description = "Family and emergencies only",
        icon = Icons.Default.Bedtime,
        color = ModeSleep
    ),
    ModeInfo(
        mode = UserMode.MEETING,
        title = "Meeting",
        description = "Urgent items from meeting attendees",
        icon = Icons.Default.Groups,
        color = ModeMeeting
    ),
    ModeInfo(
        mode = UserMode.EMERGENCY,
        title = "Emergency",
        description = "All notifications bypass filters",
        icon = Icons.Default.Warning,
        color = ModeEmergency
    )
)
