package com.veritasai.app.ui.home

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.veritasai.app.ui.theme.*

data class ScanOption(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val gradientColors: List<Color>,
    val route: String
)

private val scanOptions = listOf(
    ScanOption(
        title = "Text",
        subtitle = "Analyze messages & news",
        icon = Icons.Default.TextFields,
        gradientColors = listOf(Color(0xFF2563EB), Color(0xFF3B82F6)),
        route = "text_scan"
    ),
    ScanOption(
        title = "Image",
        subtitle = "Detect deepfakes",
        icon = Icons.Default.Image,
        gradientColors = listOf(Color(0xFF7C3AED), Color(0xFF8B5CF6)),
        route = "image_scan"
    ),
    ScanOption(
        title = "Audio/Video",
        subtitle = "Analyze media files",
        icon = Icons.Default.Videocam,
        gradientColors = listOf(Color(0xFF0EA5E9), Color(0xFF38BDF8)),
        route = "media_scan"
    ),
    ScanOption(
        title = "SMS",
        subtitle = "Detect spam messages",
        icon = Icons.Default.Sms,
        gradientColors = listOf(Color(0xFF10B981), Color(0xFF34D399)),
        route = "sms_scan"
    )
)

/**
 * Home screen with scan options grid and greeting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToScan: (String) -> Unit,
    onNavigateToHistory: () -> Unit
) {
    val uiState = viewModel.uiState
    
    // Refresh stats when screen becomes active
    LaunchedEffect(Unit) {
        viewModel.loadStats()
    }
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "🛡️ ",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = "VeritasAI",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onNavigateToHistory) {
                        Icon(
                            Icons.Outlined.History,
                            contentDescription = "History",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Hero card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = Color.Transparent)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(GradientStart, GradientMiddle, GradientEnd)
                            ),
                            shape = MaterialTheme.shapes.large
                        )
                        .padding(24.dp)
                ) {
                    Column {
                        Text(
                            text = "Verify Any Content",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Choose a scan type below to analyze content for misinformation, deepfakes, and spam.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Choose Scan Type",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            // Scan options grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(scanOptions) { option ->
                    ScanOptionCard(
                        option = option,
                        onClick = { onNavigateToScan(option.route) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Quick stats card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatItem(
                        label = "Scans", 
                        value = if (uiState.isLoading) "…" else uiState.totalScans.toString()
                    )
                    StatItem(
                        label = "Threats", 
                        value = if (uiState.isLoading) "…" else uiState.threatsFound.toString()
                    )
                    StatItem(
                        label = "Safe", 
                        value = if (uiState.isLoading) "…" else uiState.safeItems.toString()
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanOptionCard(
    option: ScanOption,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.linearGradient(option.gradientColors),
                    shape = MaterialTheme.shapes.medium
                )
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Icon(
                    imageVector = option.icon,
                    contentDescription = option.title,
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
                Column {
                    Text(
                        text = option.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = option.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
