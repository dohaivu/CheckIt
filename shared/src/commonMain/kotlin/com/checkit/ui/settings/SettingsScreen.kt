package com.checkit.ui.settings

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import checkit.shared.generated.resources.Res
import checkit.shared.generated.resources.cancel
import checkit.shared.generated.resources.color_scheme
import checkit.shared.generated.resources.color_scheme_sky_blue
import checkit.shared.generated.resources.color_scheme_sunset
import checkit.shared.generated.resources.color_scheme_system_default
import checkit.shared.generated.resources.language
import checkit.shared.generated.resources.reading_theme
import checkit.shared.generated.resources.reading_theme_dark_paper
import checkit.shared.generated.resources.reading_theme_default
import checkit.shared.generated.resources.reading_theme_gray
import checkit.shared.generated.resources.reading_theme_paper
import checkit.shared.generated.resources.reading_theme_sepia
import checkit.shared.generated.resources.reading_theme_white
import checkit.shared.generated.resources.settings_title
import checkit.shared.generated.resources.theme
import checkit.shared.generated.resources.theme_dark
import checkit.shared.generated.resources.theme_light
import checkit.shared.generated.resources.theme_system
import checkit.shared.generated.resources.version
import com.checkit.auth.GoogleAccountState
import com.checkit.ui.AppColorSchemeMode
import com.checkit.ui.AppLanguage
import com.checkit.ui.AppThemeMode
import com.checkit.ui.nested.NestedReadingTheme
import com.checkit.ui.components.AppHorizontalDivider
import com.checkit.ui.components.TinyTopAppBar
import com.checkit.domain.usecase.RebuildReflectStatsUseCase
import com.checkit.notifications.CheckInReminderForceRunner
import com.checkit.ui.guidelines.GuidelinesFolderSettingsSection
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import kotlin.time.Clock
import kotlin.time.Instant

@Composable
internal fun SettingsScreen(
    settingsViewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val backStack = remember { mutableStateListOf<NavKey>(SettingsRoute.Home) }
    val backState = rememberNavigationEventState(NavigationEventInfo.None)

    fun push(route: NavKey) {
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
        }
    }

    fun pop() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    NavigationBackHandler(
        state = backState,
        isBackEnabled = backStack.size > 1,
        onBackCompleted = { pop() }
    )

    NavDisplay(
        modifier = modifier.fillMaxSize(),
        backStack = backStack,
        onBack = { pop() },
        transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        popTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        predictivePopTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        entryProvider = { route ->
            NavEntry(route) {
                when (route) {
                    SettingsRoute.Home -> {
                        val currentState by settingsViewModel.uiState.collectAsState()
                        SettingsHomeScreen(
                            state = currentState,
                            viewModel = settingsViewModel,
                            onOpenReminders = { push(SettingsRoute.Reminders) },
                            onOpenDevOptions = { push(SettingsRoute.DevOptions) }
                        )
                    }
                    SettingsRoute.Reminders -> {
                        val currentState by settingsViewModel.uiState.collectAsState()
                        ReminderSettingsScreen(
                            state = currentState.reminders,
                            viewModel = settingsViewModel,
                            onBack = { pop() }
                        )
                    }
                    SettingsRoute.DevOptions -> {
                        DevOptionsScreen(
                            rebuildReflectStats = koinInject(),
                            checkInForceRunner = koinInject(),
                            onBack = { pop() }
                        )
                    }
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScaffold(
    title: String,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable () -> Unit = {},
    content: @Composable (Modifier) -> Unit
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TinyTopAppBar(
                title = {
                    Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                },
                navigationIcon = navigationIcon,
                actions = { actions() }
            )
        }
    ) { padding ->
        content(Modifier.padding(top = padding.calculateTopPadding()))
    }
}

@Composable
private fun SettingsHomeScreen(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onOpenReminders: () -> Unit,
    onOpenDevOptions: () -> Unit
) {
    SettingsScaffold(title = stringResource(Res.string.settings_title)) { contentModifier ->
        Column(
            modifier = contentModifier.fillMaxSize().padding(16.dp)
        ) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                item { LanguageSettings(state, viewModel) }
                item { ThemeSettings(state, viewModel) }
                item { ColorSchemeSettings(state, viewModel) }
                item { ReadingThemeSettings(state, viewModel) }
                item { AccountSettings(state.account, viewModel) }
                item {
                    SettingsRow(
                        title = "Reminders",
                        subtitle = reminderSummary(state.reminders),
                        onClick = onOpenReminders
                    )
                }
                item { BackupSettingsSection() }
                item { GuidelinesFolderSettingsSection() }
                item {
                    SettingsRow(
                        title = "Dev options",
                        subtitle = "Maintenance tools and diagnostics",
                        onClick = onOpenDevOptions
                    )
                }
            }
            Text(
                text = stringResource(Res.string.version, viewModel.versionName),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ReminderSettingsScreen(
    state: ReminderSettingsUiState,
    viewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    SettingsScaffold(
        title = "Reminders",
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        }
    ) { contentModifier ->
        LazyColumn(
            modifier = contentModifier.fillMaxSize().padding(horizontal = 16.dp),
        ) {
            item {
                ReminderRow(
                    title = "Plan",
                    subtitle = "Start the day by planning My Day",
                    enabled = state.planEnabled,
                    timeMinutes = state.planTimeMinutes,
                    onEnabledChange = viewModel::setPlanReminderEnabled,
                    onTimeChange = viewModel::setPlanReminderTimeMinutes
                )
            }
            item {
                ReminderRow(
                    title = "Review",
                    subtitle = "Close the day with a quick review",
                    enabled = state.reviewEnabled,
                    timeMinutes = state.reviewTimeMinutes,
                    onEnabledChange = viewModel::setReviewReminderEnabled,
                    onTimeChange = viewModel::setReviewReminderTimeMinutes
                )
            }
            item {
                ScheduleReminderRow(
                    enabled = state.scheduleEnabled,
                    onEnabledChange = viewModel::setScheduleReminderEnabled
                )
            }
            item {
                MyDayRemindersRow(
                    enabled = state.myDayRemindersEnabled,
                    onEnabledChange = viewModel::setMyDayRemindersEnabled
                )
            }
            item {
                CheckInReminderRow(
                    enabled = state.checkInEnabled,
                    idleThresholdMinutes = state.idleThresholdMinutes,
                    lastShownAtMillis = state.checkInLastShownAtMillis,
                    onEnabledChange = viewModel::setCheckInReminderEnabled,
                    onThresholdChange = viewModel::setIdleCheckInThresholdMinutes
                )
            }
        }
    }
}

@Composable
private fun DevOptionsScreen(
    rebuildReflectStats: RebuildReflectStatsUseCase,
    checkInForceRunner: CheckInReminderForceRunner,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var isRebuilding by remember { mutableStateOf(false) }
    var lastResult by remember { mutableStateOf<String?>(null) }
    var isForcingCheckIn by remember { mutableStateOf(false) }
    var lastForceResult by remember { mutableStateOf<String?>(null) }

    SettingsScaffold(
        title = "Dev options",
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        }
    ) { contentModifier ->
        LazyColumn(
            modifier = contentModifier.fillMaxSize().padding(horizontal = 16.dp),
        ) {
            item {
                DevActionRow(
                    title = "Rebuild reflect stats",
                    subtitle = lastResult ?: "Recompute daily rollups from source data",
                    actionLabel = if (isRebuilding) "Rebuilding…" else "Rebuild",
                    actionEnabled = !isRebuilding,
                    onAction = {
                        scope.launch {
                            isRebuilding = true
                            runCatching { rebuildReflectStats() }
                                .onSuccess {
                                    lastResult = "Last rebuilt ${formatLastShown(Clock.System.now().toEpochMilliseconds())}"
                                }
                                .onFailure { error ->
                                    lastResult = "Failed: ${error.message ?: "unknown error"}"
                                }
                            isRebuilding = false
                        }
                    }
                )
            }
            item {
                DevActionRow(
                    title = "Force check-in reminder",
                    subtitle = lastForceResult ?: "Bypass quiet hours + cooldown and run now",
                    actionLabel = if (isForcingCheckIn) "Running…" else "Run",
                    actionEnabled = !isForcingCheckIn,
                    onAction = {
                        scope.launch {
                            isForcingCheckIn = true
                            runCatching { checkInForceRunner.forceRun() }
                                .onSuccess { outcome ->
                                    lastForceResult = "Last run $outcome"
                                }
                                .onFailure { error ->
                                    lastForceResult = "Failed: ${error.message ?: "unknown error"}"
                                }
                            isForcingCheckIn = false
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun DevActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    actionEnabled: Boolean,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        TextButton(
            onClick = onAction,
            enabled = actionEnabled,
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier.height(32.dp)
        ) {
            Text(actionLabel)
        }
    }
    AppHorizontalDivider()
}

@Composable
private fun ReminderRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    timeMinutes: Int,
    onEnabledChange: (Boolean) -> Unit,
    onTimeChange: (Int) -> Unit
) {
    var showTimePicker by remember { mutableStateOf(false) }

    SwitchSettingsRow(
        title = title,
        subtitle = subtitle,
        enabled = enabled,
        onEnabledChange = onEnabledChange,
        contentModifier = Modifier.clickable(enabled = enabled) { showTimePicker = true }
    ) {
        Text(
            text = formatTime(timeMinutes),
            modifier = Modifier.padding(top = 4.dp),
            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }

    if (showTimePicker) {
        ReminderTimePickerDialog(
            title = title,
            initialMinutes = timeMinutes,
            onDismiss = { showTimePicker = false },
            onConfirm = { minutes ->
                onTimeChange(minutes)
                showTimePicker = false
            }
        )
    }
}

@Composable
private fun SwitchSettingsRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Default.Notifications,
    contentModifier: Modifier = Modifier,
    extraContent: @Composable ColumnScope.() -> Unit = {}
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f).then(contentModifier)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                extraContent()
            }
            Switch(checked = enabled, onCheckedChange = onEnabledChange)
        }
        AppHorizontalDivider()
    }
}

@Composable
private fun ScheduleReminderRow(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit
) {
    SwitchSettingsRow(
        title = "Schedule",
        subtitle = "Reminds when timed My Day items start",
        enabled = enabled,
        onEnabledChange = onEnabledChange
    )
}

@Composable
private fun MyDayRemindersRow(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit
) {
    SwitchSettingsRow(
        title = "My Day reminders section",
        subtitle = "Display goal & review reminder section in My Day",
        enabled = enabled,
        onEnabledChange = onEnabledChange
    )
}

@Composable
private fun CheckInReminderRow(
    enabled: Boolean,
    idleThresholdMinutes: Int,
    lastShownAtMillis: Long?,
    onEnabledChange: (Boolean) -> Unit,
    onThresholdChange: (Int) -> Unit
) {
    var showThresholdPicker by remember { mutableStateOf(false) }
    SwitchSettingsRow(
        title = "CheckIn",
        subtitle = "Checks every 30 minutes when nothing is Done for a while",
        enabled = enabled,
        onEnabledChange = onEnabledChange
    ) {
        Text(
            text = "Nudge after ${idleThresholdMinutes}m idle",
            modifier = Modifier.padding(top = 4.dp).clickable(enabled = enabled) { showThresholdPicker = true },
            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = lastShownAtMillis?.let { "Last shown ${formatLastShown(it)}" } ?: "Last shown never",
            modifier = Modifier.padding(top = 4.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
    }

    if (showThresholdPicker) {
        IdleThresholdPickerDialog(
            initialMinutes = idleThresholdMinutes,
            onDismiss = { showThresholdPicker = false },
            onConfirm = { minutes ->
                onThresholdChange(minutes)
                showThresholdPicker = false
            }
        )
    }
}

private val IdleThresholdOptions = listOf(30, 45, 60, 90, 120)

@Composable
private fun IdleThresholdPickerDialog(
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var selected by remember(initialMinutes) { mutableStateOf(initialMinutes) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Idle threshold") },
        text = {
            Column {
                IdleThresholdOptions.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { selected = option }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected == option, onClick = { selected = option })
                        Spacer(Modifier.size(8.dp))
                        Text("After ${option}m with no Done")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderTimePickerDialog(
    title: String,
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val timePickerState = rememberTimePickerState(
        initialHour = initialMinutes / 60,
        initialMinute = initialMinutes % 60,
        is24Hour = false
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = timePickerState) },
        confirmButton = {
            TextButton(onClick = { onConfirm(timePickerState.hour * 60 + timePickerState.minute) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        }
    )
}

@Composable
internal fun SettingsRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null)
        }
        AppHorizontalDivider()
    }
}

@Composable
private fun LanguageSettings(state: SettingsUiState, viewModel: SettingsViewModel) {
    SelectionSetting(
        title = stringResource(Res.string.language),
        selected = state.language,
        options = AppLanguage.entries,
        label = { it.label },
        onSelected = viewModel::setLanguage
    )
}

@Composable
private fun ThemeSettings(state: SettingsUiState, viewModel: SettingsViewModel) {
    SelectionSetting(
        title = stringResource(Res.string.theme),
        selected = state.themeMode,
        options = AppThemeMode.entries,
        label = { it.label() },
        onSelected = viewModel::setThemeMode
    )
}

@Composable
private fun ColorSchemeSettings(state: SettingsUiState, viewModel: SettingsViewModel) {
    SelectionSetting(
        title = stringResource(Res.string.color_scheme),
        selected = state.colorSchemeMode,
        options = AppColorSchemeMode.entries,
        label = { it.label() },
        onSelected = viewModel::setColorSchemeMode
    )
}

@Composable
private fun ReadingThemeSettings(state: SettingsUiState, viewModel: SettingsViewModel) {
    SelectionSetting(
        title = stringResource(Res.string.reading_theme),
        selected = state.nestedReadingTheme,
        options = NestedReadingTheme.entries,
        label = { it.label() },
        onSelected = viewModel::setNestedReadingTheme
    )
}

@Composable
private fun AccountSettings(account: GoogleAccountState, viewModel: SettingsViewModel) {
    val signedIn = !account.isAnonymous && account.email != null
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Account", fontWeight = FontWeight.SemiBold)
                Text(
                    if (signedIn) "Signed in as ${account.email}"
                    else "Not signed in — notes stay on this device",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (account.busy) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            } else if (signedIn) {
                TextButton(
                    onClick = viewModel::signOut,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.height(32.dp)
                ) { Text("Sign out") }
            } else {
                Button(onClick = viewModel::signInWithGoogle) { Text("Sign in with Google") }
            }
        }
        if (account.errorMessage != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    account.errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = viewModel::clearAccountError,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.height(32.dp)
                ) { Text("Dismiss") }
            }
        }
        AppHorizontalDivider()
    }
}

@Composable
private fun SettingValueRow(
    title: String,
    value: String,
    onClick: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Default.ChevronRight, contentDescription = null)
        }
        AppHorizontalDivider()
    }
}

@Composable
private fun <T> SelectionSetting(
    title: String,
    selected: T,
    options: List<T>,
    label: @Composable (T) -> String,
    onSelected: (T) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }

    SettingValueRow(
        title = title,
        value = label(selected),
        onClick = { showDialog = true }
    )

    if (showDialog) {
        SelectionDialog(
            title = title,
            selected = selected,
            options = options,
            label = label,
            onDismiss = { showDialog = false },
            onSelected = { option ->
                onSelected(option)
                showDialog = false
            }
        )
    }
}

@Composable
private fun AppThemeMode.label(): String = when (this) {
    AppThemeMode.System -> stringResource(Res.string.theme_system)
    AppThemeMode.Light -> stringResource(Res.string.theme_light)
    AppThemeMode.Dark -> stringResource(Res.string.theme_dark)
}

@Composable
private fun AppColorSchemeMode.label(): String = when (this) {
    AppColorSchemeMode.Sunset -> stringResource(Res.string.color_scheme_sunset)
    AppColorSchemeMode.SkyBlue -> stringResource(Res.string.color_scheme_sky_blue)
    AppColorSchemeMode.SystemDefault -> stringResource(Res.string.color_scheme_system_default)
}

@Composable
private fun NestedReadingTheme.label(): String = when (this) {
    NestedReadingTheme.Default -> stringResource(Res.string.reading_theme_default)
    NestedReadingTheme.Paper -> stringResource(Res.string.reading_theme_paper)
    NestedReadingTheme.Sepia -> stringResource(Res.string.reading_theme_sepia)
    NestedReadingTheme.White -> stringResource(Res.string.reading_theme_white)
    NestedReadingTheme.Gray -> stringResource(Res.string.reading_theme_gray)
    NestedReadingTheme.DarkPaper -> stringResource(Res.string.reading_theme_dark_paper)
}

private fun reminderSummary(state: ReminderSettingsUiState): String {
    val enabledCount = listOf(state.planEnabled, state.reviewEnabled, state.checkInEnabled, state.scheduleEnabled).count { it }
    return when (enabledCount) {
        0 -> "All reminders off"
        4 -> "Plan ${formatTime(state.planTimeMinutes)}, Review ${formatTime(state.reviewTimeMinutes)}, CheckIn ${state.idleThresholdMinutes}m idle, Schedule on"
        else -> "$enabledCount reminders on"
    }
}

private fun formatTime(minutes: Int): String {
    val normalized = minutes.coerceIn(0, 24 * 60 - 1)
    val hour = normalized / 60
    val minute = normalized % 60
    val displayHour = when (val hour12 = hour % 12) {
        0 -> 12
        else -> hour12
    }
    val suffix = if (hour < 12) "AM" else "PM"
    return "$displayHour:${minute.toString().padStart(2, '0')} $suffix"
}

private fun formatLastShown(millis: Long): String {
    val dateTime = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZoneContext.System.currentTimeZone())
    return "${dateTime.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)} " +
        "${dateTime.day}, ${dateTime.year} at ${formatTime(dateTime.hour * 60 + dateTime.minute)}"
}

@Composable
private fun SelectionRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
            contentColor = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = onClick
            )
            Text(
                text = text,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }
}

@Composable
private fun <T> SelectionDialog(
    title: String,
    selected: T,
    options: List<T>,
    label: @Composable (T) -> String,
    onDismiss: () -> Unit,
    onSelected: (T) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    SelectionRow(
                        text = label(option),
                        selected = selected == option,
                        onClick = { onSelected(option) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        }
    )
}
