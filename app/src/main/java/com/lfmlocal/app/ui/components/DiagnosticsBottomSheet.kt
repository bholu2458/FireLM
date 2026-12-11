package com.lfmlocal.app.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lfmlocal.app.ui.ChatViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsBottomSheet(
    vm: ChatViewModel,
    initialTab: Int = 0,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var showClearConfirm by remember { mutableStateOf(false) }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Chat History?") },
            text = { Text("This deletes all saved conversation messages and resets the KV cache.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        vm.clearChat()
                        onDismiss()
                    }
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Control Center",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                TextButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // 3-Tab Segmented Switcher
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                ) {
                    listOf("Engine", "Tuning", "Persona").forEachIndexed { idx, label ->
                        val active = selectedTab == idx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                                .clickable { selectedTab = idx }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (selectedTab) {
                    0 -> EngineTabContent(vm)
                    1 -> TuningTabContent(vm)
                    else -> PersonaTabContent(vm, onRequestClearChat = { showClearConfirm = true })
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun EngineTabContent(vm: ChatViewModel) {
    // Hardware Acceleration
    SectionHeader("COMPUTE BACKEND")
    SegmentedCard(
        options = listOf("GPU" to "Vulkan GPU", "CPU" to "CPU (KleidiAI)"),
        selectedKey = vm.computeBackend,
        onSelect = { vm.selectComputeBackend(it) }
    )

    if (vm.computeBackend == "GPU") {
        SheetParameterSlider(
            label = "GPU Offload Layers",
            valueText = "${vm.gpuLayers} / 64",
            value = vm.gpuLayers.coerceIn(1, 64).toFloat(),
            range = 1f..64f,
            steps = 0,
            onValueChange = { vm.selectGpuOffloadLayers(it.toInt()) }
        )
    }

    // Context Window
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SectionHeader("CONTEXT WINDOW")
        Text(
            text = "${vm.contextWindowSize} tokens",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
    SegmentedCard(
        options = listOf(2048 to "2K (Fast)", 4096 to "4K (Balanced)", 8192 to "8K (Long)"),
        selectedKey = vm.contextWindowSize,
        onSelect = { vm.selectContextSize(it) }
    )

    // Acceleration Deck
    SectionHeader("INFERENCE ACCELERATION")
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ToggleRow(
                title = "N-Gram Speculative Draft",
                subtitle = "Batch-verifies matching context tokens (0 MB extra RAM)",
                checked = vm.speculativeDecoding,
                onCheckedChange = { vm.updateSpeculativeDecoding(it) }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "KV Cache Precision",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (vm.kvCacheType == "Q4_0") "50% RAM" else "Higher Precision",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                SegmentedCard(
                    options = listOf("Q4_0" to "Q4_0 (Compact)", "Q8_0" to "Q8_0 (Default)"),
                    selectedKey = vm.kvCacheType,
                    onSelect = { vm.selectKvCacheType(it) },
                    containerColor = MaterialTheme.colorScheme.surface
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            ToggleRow(
                title = "Sustained Performance Mode",
                subtitle = "Requests steady SoC clocks via Android Window API",
                checked = vm.sustainedPerformanceMode,
                onCheckedChange = { vm.updateSustainedPerformance(it) }
            )
        }
    }

    // Benchmark
    SectionHeader("SOC SPEED BENCHMARK")
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Evaluate CPU vs Vulkan",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Measures TTFT & decode speed on your chipset",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { vm.runSocBenchmark() },
                    enabled = !vm.busy && !vm.isBenchmarking && vm.isModelDownloaded(vm.selectedModel),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (vm.isBenchmarking) "Running…" else "Run Test",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (vm.isBenchmarking) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant
                )
                Text(
                    text = vm.benchmarkStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            vm.benchmarkResult?.let { res ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("CPU (KleidiAI)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                                Text(String.format(java.util.Locale.US, "%.1f tok/s", res.cpuTokPerSec), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("TTFT: ${res.cpuTtftMs}ms", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("GPU (Vulkan)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                                Text(
                                    text = if (res.gpuTokPerSec != null && res.gpuTokPerSec > 0f) String.format(java.util.Locale.US, "%.1f tok/s", res.gpuTokPerSec) else "N/A",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (res.gpuTtftMs != null) "TTFT: ${res.gpuTtftMs}ms" else "CPU fallback",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }

                        Text(res.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)

                        if (vm.computeBackend != res.recommendedBackend) {
                            Button(
                                onClick = { vm.applyBenchmarkRecommendation() },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Switch to ${res.recommendedBackend}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }

    // Telemetry Readout
    SectionHeader("DEVICE TELEMETRY")
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TelemetryRow("Memory", vm.deviceRamInfo)
            TelemetryRow("CPU Cores", "${Runtime.getRuntime().availableProcessors()} Cores")
            TelemetryRow("Active Context", "${vm.activeContextTokens} Tokens")
            TelemetryRow("Target ABI", Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a")
        }
    }
}

@Composable
private fun TuningTabContent(vm: ChatViewModel) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SectionHeader("SAMPLING PARAMETERS")
        TextButton(
            onClick = {
                vm.updateTemperature(0.7f)
                vm.updateMaxTokens(512)
                vm.updateTopP(0.95f)
                vm.updateRepeatPenalty(1.05f)
            },
            contentPadding = PaddingValues(0.dp)
        ) {
            Text("Reset Defaults", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SheetParameterSlider(
                label = "Creativity (Temperature)",
                valueText = String.format(java.util.Locale.US, "%.2f", vm.temperature),
                value = vm.temperature,
                range = 0.0f..1.5f,
                steps = 14,
                onValueChange = { vm.updateTemperature(it) }
            )
            SheetParameterSlider(
                label = "Max Generation Tokens",
                valueText = "${vm.maxTokens} tok",
                value = vm.maxTokens.toFloat(),
                range = 64f..2048f,
                steps = 15,
                onValueChange = { vm.updateMaxTokens(it.toInt()) }
            )
            SheetParameterSlider(
                label = "Nucleus Sampling (Top-P)",
                valueText = String.format(java.util.Locale.US, "%.2f", vm.topP),
                value = vm.topP,
                range = 0.1f..1.0f,
                steps = 8,
                onValueChange = { vm.updateTopP(it) }
            )
            SheetParameterSlider(
                label = "Repetition Penalty",
                valueText = String.format(java.util.Locale.US, "%.2f", vm.repeatPenalty),
                value = vm.repeatPenalty,
                range = 1.0f..1.5f,
                steps = 9,
                onValueChange = { vm.updateRepeatPenalty(it) }
            )
        }
    }

    SectionHeader("CPU THREAD SCHEDULING")
    val maxCores = maxOf(2, Runtime.getRuntime().availableProcessors())
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SheetParameterSlider(
                label = "CPU Decode Threads",
                valueText = "${vm.cpuThreads} threads",
                value = vm.cpuThreads.coerceIn(1, maxCores).toFloat(),
                range = 1f..maxCores.toFloat(),
                steps = maxOf(0, maxCores - 2),
                onValueChange = { vm.selectThreads(it.toInt()) }
            )
            Text(
                text = "3–4 threads keeps decode on prime Cortex cores without triggering thermal throttling.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
    }
}

@Composable
private fun PersonaTabContent(vm: ChatViewModel, onRequestClearChat: () -> Unit) {
    SectionHeader("APPEARANCE")
    SegmentedCard(
        options = listOf("system" to "System", "dark" to "Dark", "light" to "Light"),
        selectedKey = vm.themeMode,
        onSelect = { vm.updateThemeMode(it) }
    )

    SectionHeader("SYSTEM DIRECTIVES")
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ToggleRow(
                title = "Enable Custom Directives",
                subtitle = "Prepend system instructions to every prompt",
                checked = vm.systemPromptEnabled,
                onCheckedChange = { vm.updateSystemPromptEnabled(it) }
            )

            if (vm.systemPromptEnabled) {
                OutlinedTextField(
                    value = vm.systemPrompt,
                    onValueChange = { vm.updateSystemPrompt(it) },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    placeholder = { Text("e.g. Be direct, factual, and concise.", color = MaterialTheme.colorScheme.tertiary) },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        cursorColor = MaterialTheme.colorScheme.primary,
                        selectionColors = TextSelectionColors(
                            handleColor = MaterialTheme.colorScheme.primary,
                            backgroundColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                        )
                    )
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "Direct" to "Be direct, factual, and concise.",
                        "Code" to "Output clean, idiomatic code with minimal prose.",
                        "Tutor" to "Explain concepts step by step with clear examples."
                    ).forEach { (title, preset) ->
                        OutlinedButton(
                            onClick = { vm.updateSystemPrompt(preset) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            Text(title, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    SectionHeader("CONVERSATION DATA")
    Surface(
        onClick = onRequestClearChat,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Clear Chat History & Reset Context",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.tertiary,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun <T> SegmentedCard(
    options: List<Pair<T, String>>,
    selectedKey: T,
    onSelect: (T) -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            options.forEach { (key, label) ->
                val active = selectedKey == key
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                        .clickable { onSelect(key) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                uncheckedThumbColor = MaterialTheme.colorScheme.tertiary
            )
        )
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun SheetParameterSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
            )
        )
    }
}
