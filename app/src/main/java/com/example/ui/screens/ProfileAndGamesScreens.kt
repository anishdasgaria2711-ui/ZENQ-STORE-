package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.Achievement
import com.example.domain.LocalBundle
import com.example.domain.StoreApp
import com.example.domain.UserProgress
import com.example.ui.components.EmptyOrErrorState
import com.example.ui.components.SubScreenTopBar
import com.example.ui.motion.ZenqAnimatedProgressBar
import com.example.ui.motion.zenqStaggerEntrance
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarn
import kotlin.random.Random

@Composable
fun ProfileScreen(
    progress: UserProgress,
    achievements: List<Achievement>,
    onBack: () -> Unit,
    onRename: (String) -> Unit,
) {
    BackHandler { onBack() }
    var showRenameDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        SubScreenTopBar(
            title = "Pilot Profile",
            subtitle = "Local device stats & achievements",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showRenameDialog = true }) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit display name")
                }
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(progress.displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Level ${progress.level} • ${progress.tier} Tier • ${progress.xp} XP",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        ZenqAnimatedProgressBar(
                            progress = progress.xpIntoLevel / 100f,
                            height = 8.dp,
                        )
                        Text(
                            "${progress.xpIntoLevel}/100 XP to Level ${progress.level + 1} • Stored locally on this device (no cloud account required).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatBox("Explored", "${progress.appsViewed}", Modifier.weight(1f))
                    StatBox("Downloads", "${progress.downloadsCompleted}", Modifier.weight(1f))
                    StatBox("Scans", "${progress.scansCompleted}", Modifier.weight(1f))
                    StatBox("Dino Best", "${progress.dinoHighScore}", Modifier.weight(1f))
                }
            }
            item {
                Text(
                    "Achievements (${achievements.count { it.unlocked }}/${achievements.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            itemsIndexed(achievements, key = { _, it -> it.id }) { idx, ach ->
                val iconTint by animateColorAsState(
                    targetValue = if (ach.unlocked) StatusSafe else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    label = "ach_tint",
                )
                Card(
                    modifier = Modifier.zenqStaggerEntrance(idx),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (ach.unlocked) {
                            StatusSafe.copy(alpha = 0.08f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = if (ach.unlocked) Icons.Rounded.CheckCircle else Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            tint = iconTint,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ach.title, style = MaterialTheme.typography.titleSmall)
                            Text(ach.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("+${ach.xpReward} XP", style = MaterialTheme.typography.labelSmall, color = if (ach.unlocked) StatusSafe else StatusWarn)
                    }
                }
            }
            item { Spacer(Modifier.height(48.dp)) }
        }
    }

    if (showRenameDialog) {
        var name by remember { mutableStateOf(progress.displayName) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Update Display Name") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Pilot Name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(onClick = { onRename(name); showRenameDialog = false }, enabled = name.isNotBlank()) {
                    Text("Save")
                }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun BundlesScreen(
    bundles: List<LocalBundle>,
    allApps: List<StoreApp>,
    onBack: () -> Unit,
    onCreateBundle: (String, String, List<String>) -> Unit,
    onDeleteBundle: (String) -> Unit,
    onOpenApp: (StoreApp) -> Unit,
) {
    BackHandler { onBack() }
    var showCreate by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        SubScreenTopBar(
            title = "App Bundles",
            subtitle = "Curated local collections",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showCreate = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Create bundle")
                }
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (bundles.isEmpty()) {
                item {
                    EmptyOrErrorState(
                        icon = Icons.Rounded.Inventory2,
                        title = "No bundles created",
                        message = "Group your favorite open-source apps into reusable local setup bundles.",
                        actionLabel = "Create Bundle",
                        onAction = { showCreate = true },
                    )
                }
            } else {
                items(bundles, key = { it.id }) { bundle ->
                    val members = allApps.filter { it.id in bundle.appIds }
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bundle.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${members.size} apps • ${bundle.description.ifBlank { "Local collection" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { onDeleteBundle(bundle.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete bundle")
                                }
                            }
                            members.forEach { app ->
                                Surface(
                                    onClick = { onOpenApp(app) },
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        com.example.ui.components.ZenqAppIcon(
                                            iconUrl = app.iconUrl,
                                            appName = app.name,
                                            category = app.category,
                                            repoUrl = app.repoUrl,
                                            githubRepo = app.githubRepo,
                                            gitlabRepo = app.gitlabRepo,
                                            codebergRepo = app.codebergRepo,
                                            size = 34.dp,
                                            cornerRadius = 9.dp,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(app.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                            Text(app.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        val picked = remember { mutableStateListOf<String>() }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New App Bundle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Bundle Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, singleLine = true)
                    Text("Pick apps:", style = MaterialTheme.typography.labelMedium)
                    Column(modifier = Modifier.height(160.dp)) {
                        LazyColumn {
                            items(allApps.take(25), key = { it.id }) { app ->
                                val isChecked = app.id in picked
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (isChecked) picked.remove(app.id) else picked.add(app.id)
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = {
                                            if (it) picked.add(app.id) else picked.remove(app.id)
                                        },
                                    )
                                    com.example.ui.components.ZenqAppIcon(
                                        iconUrl = app.iconUrl,
                                        appName = app.name,
                                        category = app.category,
                                        repoUrl = app.repoUrl,
                                        githubRepo = app.githubRepo,
                                        gitlabRepo = app.gitlabRepo,
                                        codebergRepo = app.codebergRepo,
                                        size = 28.dp,
                                        cornerRadius = 7.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(app.name, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { onCreateBundle(name, desc, picked.toList()); showCreate = false },
                    enabled = name.isNotBlank(),
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun DinoRunScreen(
    bestScore: Int,
    onBack: () -> Unit,
    onScoreRecorded: (Int) -> Unit,
) {
    BackHandler { onBack() }
    var running by remember { mutableStateOf(false) }
    var gameOver by remember { mutableStateOf(false) }
    var score by remember { mutableIntStateOf(0) }
    var dinoY by remember { mutableFloatStateOf(0f) } // 0 = ground, positive = up
    var velocityY by remember { mutableFloatStateOf(0f) }
    var obstacleX by remember { mutableFloatStateOf(1.1f) }
    var obstacleHeight by remember { mutableFloatStateOf(0.14f) }
    var groundOffset by remember { mutableFloatStateOf(0f) }

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLow

    // Frame-synced delta-time physics (smooth & consistent at 60/90/120Hz)
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var lastNanos = 0L
        var scoreAccum = 0f
        while (running) {
            withFrameNanos { nanos ->
                if (lastNanos == 0L) {
                    lastNanos = nanos
                    return@withFrameNanos
                }
                val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = nanos
                val step = dt * 60f

                scoreAccum += step
                if (scoreAccum >= 1f) {
                    val delta = scoreAccum.toInt()
                    score += delta
                    scoreAccum -= delta
                }

                velocityY -= 0.0042f * step
                dinoY = (dinoY + velocityY * step).coerceAtLeast(0f)
                if (dinoY == 0f) velocityY = 0f

                val speed = (0.015f + (score / 1500f).coerceAtMost(0.018f)) * step
                obstacleX -= speed
                groundOffset = (groundOffset + speed) % 0.12f
                if (obstacleX < -0.1f) {
                    obstacleX = 1.1f + Random.nextFloat() * 0.25f
                    obstacleHeight = 0.11f + Random.nextFloat() * 0.09f
                }

                val hitX = obstacleX in 0.11f..0.21f
                val hitY = dinoY < obstacleHeight
                if (hitX && hitY) {
                    running = false
                    gameOver = true
                    onScoreRecorded(score)
                }
            }
        }
    }

    fun jumpOrStart() {
        if (!running) {
            score = 0
            dinoY = 0f
            velocityY = 0f
            obstacleX = 1.1f
            groundOffset = 0f
            gameOver = false
            running = true
        } else if (dinoY <= 0.01f) {
            velocityY = 0.056f
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("dino_run_screen"),
    ) {
        SubScreenTopBar(
            title = "Dino Run",
            subtitle = "Score: $score • Best: ${maxOf(bestScore, score)}",
            onBack = onBack,
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { jumpOrStart() }
                    },
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = surfaceColor),
            ) {
                Box(Modifier.fillMaxSize()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val groundY = size.height * 0.78f
                        // Ground line + scrolling parallax ticks
                        drawLine(
                            color = primary.copy(alpha = 0.45f),
                            start = Offset(0f, groundY),
                            end = Offset(size.width, groundY),
                            strokeWidth = 4f,
                        )
                        val tickSpacing = size.width * 0.12f
                        var tickX = -(groundOffset * size.width)
                        while (tickX < size.width) {
                            drawLine(
                                color = primary.copy(alpha = 0.22f),
                                start = Offset(tickX, groundY + 14f),
                                end = Offset(tickX + 18f, groundY + 14f),
                                strokeWidth = 3f,
                            )
                            tickX += tickSpacing
                        }
                        // ZENQ runner cube with subtle vertical stretch while airborne
                        val stretch = (velocityY * 2.2f).coerceIn(-0.08f, 0.14f)
                        val baseSize = size.height * 0.14f
                        val dinoW = baseSize * (1f - stretch * 0.5f)
                        val dinoH = baseSize * (1f + stretch)
                        val dinoX = size.width * 0.14f
                        val dTop = groundY - dinoH - (dinoY * size.height * 0.9f)
                        drawRoundRect(
                            color = primary,
                            topLeft = Offset(dinoX, dTop),
                            size = Size(dinoW, dinoH),
                            cornerRadius = CornerRadius(14f, 14f),
                        )
                        // Obstacle block
                        val obsW = size.width * 0.055f
                        val obsH = size.height * obstacleHeight
                        val obsLeft = obstacleX * size.width
                        drawRoundRect(
                            color = tertiary,
                            topLeft = Offset(obsLeft, groundY - obsH),
                            size = Size(obsW, obsH),
                            cornerRadius = CornerRadius(8f, 8f),
                        )
                    }
                    if (!running) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = primary, modifier = Modifier.size(38.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (gameOver) "Game Over — Score $score" else "Tap anywhere to jump & play",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Earn local Pilot XP for high scores!",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Button(
                onClick = { jumpOrStart() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("dino_action_button"),
            ) {
                Text(if (running) "Jump" else if (gameOver) "Play Again" else "Start Run")
            }
        }
    }
}
