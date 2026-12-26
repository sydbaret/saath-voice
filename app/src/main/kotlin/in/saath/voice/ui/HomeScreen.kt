package `in`.saath.voice.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.saath.voice.R
import `in`.saath.voice.backend.BackendState
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.command.CommandType
import `in`.saath.voice.language.Language
import `in`.saath.voice.ui.PhotoPreviewDialog
import `in`.saath.voice.ui.TouchActionPanel

internal enum class HomeAction(val label: Int, val event: HomeEvent) {
    Speak(R.string.home_speak, HomeEvent.Speak),
    Contacts(R.string.btn_find_contact, HomeEvent.Find),
    Add(R.string.home_add, HomeEvent.Add)
}

@Composable
internal fun HomeScreen(state: HomeState, event: (HomeEvent) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val short = maxHeight < SaathSize.shortHeight
        val wide = maxWidth >= SaathSize.wideWidth && maxHeight < SaathSize.landscapeHeight
        val shallow = wide && maxHeight < SaathSize.shallowHeight
        val compact = short || maxWidth < SaathSize.compactWidth
        val inset = if (compact) SaathSize.regular else SaathSize.large
        val diameter = when {
            LocalDensity.current.fontScale > 1.5f -> SaathSize.largeTextAction
            shallow -> SaathSize.shallowAction
            wide -> SaathSize.landscapeAction
            compact -> SaathSize.compactAction
            else -> (maxWidth * .57f).coerceAtMost(SaathSize.maxAction)
        }
        val clearance = when {
            wide -> SaathSize.tiny
            short -> SaathSize.gutter
            else -> SaathSize.section
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                .padding(start = inset, end = inset, top = SaathSize.small, bottom = clearance),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HomeHeader(state.language, event)
            if (state.directory == HomeDirectory.Loading) {
                Text(stringResource(R.string.ui_loading))
                Spacer(Modifier.height(SaathSize.touch))
            } else {
                val first = state.directory == HomeDirectory.Empty
                val primary = if (first) HomeAction.Add else HomeAction.Speak
                val other = if (first) HomeAction.Speak else HomeAction.Add
                Column(
                    Modifier.padding(vertical = clearance),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        stringResource(if (first) R.string.home_empty else R.string.home_question),
                        Modifier.semantics { heading() },
                        style = if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge,
                        textAlign = TextAlign.Center
                    )
                    if (wide) {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = if (shallow) SaathSize.small else SaathSize.regular),
                            horizontalArrangement = Arrangement.spacedBy(SaathSize.section),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Route(HomeAction.Contacts, event, Modifier.weight(1f))
                            MainAction(primary, diameter) { event(primary.event) }
                            Route(other, event, Modifier.weight(1f))
                        }
                    } else {
                        Spacer(Modifier.height(clearance + SaathSize.large))
                        MainAction(primary, diameter) { event(primary.event) }
                        Spacer(Modifier.height(SaathSize.section))
                    }
                    HomeStatus(state, event)
                }
                if (!wide) HomeRoutes(other, event)
            }
        }
    }
    if (state.directory == HomeDirectory.Saved && state.contacts.isNotEmpty()) {
        LazyColumn(modifier = Modifier.fillMaxWidth().padding(vertical = SaathSize.section)) {
            items(state.contacts) { contact ->
                Card(
                    onClick = { event(HomeEvent.TouchSelectPerson(contact.id)) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(SaathSize.medium),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SaathSize.medium)
                    ) {
                        Box(
                            modifier = Modifier.size(48.dp).background(
                                MaterialTheme.colorScheme.primaryContainer, CircleShape
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                contact.exactName[0].toString(),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(contact.exactName, style = MaterialTheme.typography.titleMedium)
                            contact.whatsAppNumber?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
    if (state.selectedPerson != null) {
        TouchActionPanel(
            person = state.selectedPerson!!,
            onAction = { action ->
                if (action == CommandType.CHOOSE_PHOTO) {
                    event(HomeEvent.TouchSelectPhoto(state.selectedPerson!!.id))
                } else {
                    event(HomeEvent.TouchSelectAction(action))
                }
            },
            onCancel = { event(HomeEvent.TouchCancel) },
            onLanguage = { event(HomeEvent.Language) }
        )
    }
    state.photoPreview?.let { preview ->
        PhotoPreviewDialog(
            person = preview.person,
            uri = preview.uri,
            onChangePhoto = { event(HomeEvent.PhotoCancel) },
            onChangePerson = { event(HomeEvent.PhotoCancel) },
            onContinue = { event(HomeEvent.PhotoShare) },
            onCancel = { event(HomeEvent.PhotoCancel) }
        )
    }
    state.voice?.let { VoiceInteractionPanel(panel = it, event = event) }
}

@Composable
private fun HomeStatus(state: HomeState, event: (HomeEvent) -> Unit) {
    if (!state.backend.speechReady) {
        TextButton(
            modifier = Modifier.heightIn(min = SaathSize.touch).semantics { liveRegion = LiveRegionMode.Polite },
            onClick = { event(HomeEvent.Settings) }
        ) {
            Text(stringResource(if (state.backend.connecting) R.string.connecting else R.string.home_paused),
                textAlign = TextAlign.Center)
        }
    }
    if (state.directory == HomeDirectory.Failed) {
        Text(stringResource(R.string.load_failed), color = MaterialTheme.colorScheme.error,
            modifier = Modifier.pressFeedback().semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
private fun HomeHeader(language: Language, event: (HomeEvent) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(SaathSize.small),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Brand()
        Row(horizontalArrangement = Arrangement.spacedBy(SaathSize.small), verticalAlignment = Alignment.CenterVertically) {
            val languageName = stringResource(language.label)
            val choose = stringResource(R.string.btn_language)
            Surface(
                onClick = { event(HomeEvent.Language) }, shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.pressFeedback().semantics {
                    role = Role.Button
                    contentDescription = choose
                    stateDescription = languageName
                }
            ) {
                Row(
                    Modifier.heightIn(min = SaathSize.touch).padding(start = SaathSize.medium, end = SaathSize.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(languageName, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge)
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(SaathSize.icon))
                }
            }
            TextButton(
                onClick = { event(HomeEvent.Settings) },
                modifier = Modifier.heightIn(min = SaathSize.touch),
                contentPadding = PaddingValues(horizontal = SaathSize.tiny),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
            ) {
                Icon(Icons.Outlined.Settings, null, Modifier.size(SaathSize.icon))
                Spacer(Modifier.width(SaathSize.tiny))
                Text(stringResource(R.string.btn_settings))
            }
        }
    }
}

@Composable
private fun MainAction(action: HomeAction, diameter: Dp, onClick: () -> Unit) {
    val label = stringResource(if (action == HomeAction.Add) R.string.home_first_add else action.label)
    val halo = MaterialTheme.colorScheme.primaryContainer
    val shadow = MaterialTheme.colorScheme.primary
    Box(Modifier.drawBehind {
        val radius = size.minDimension / 2
        // Echo the two overlapping voices in the wordmark. No pulsing or idle animation.
        val warm = center + Offset(radius * .67f, -radius * .68f)
        drawCircle(Brush.radialGradient(listOf(SaathInk.glow, Color.Transparent),
            center = warm, radius = radius * .85f), radius * .85f, warm)
        drawCircle(halo.copy(alpha = .56f), radius * 1.24f, center + Offset(-radius * .09f, -.02f * radius))
        drawCircle(halo.copy(alpha = .54f), radius * 1.17f, center + Offset(radius * .13f, radius * .04f))
        val low = center + Offset(0f, radius * .16f)
        drawCircle(Brush.radialGradient(
            .60f to shadow.copy(alpha = .34f), 1f to Color.Transparent,
            center = low, radius = radius * 1.25f
        ), radius * 1.25f, low)
    }) {
        Surface(
            onClick = onClick, shape = CircleShape,
            color = SaathInk.cobalt, contentColor = SaathInk.face,
            modifier = Modifier.pressFeedback().width(diameter).heightIn(min = diameter).semantics { role = Role.Button }
        ) {
            Column(
                Modifier.background(Brush.verticalGradient(listOf(SaathInk.crest, SaathInk.cobalt, SaathInk.shade)))
                    .padding(if (diameter < SaathSize.landscapeAction) SaathSize.small else SaathSize.regular),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                HomeGlyph(action, Modifier.size(diameter * .43f), prominent = true)
                Spacer(Modifier.height(SaathSize.small))
                Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun HomeRoutes(other: HomeAction, event: (HomeEvent) -> Unit) {
    val stackRoutes = LocalDensity.current.fontScale > 1.3f
    val gap = Arrangement.spacedBy(SaathSize.medium)
    if (stackRoutes) {
        Column(verticalArrangement = gap) {
            Route(HomeAction.Contacts, event, Modifier.fillMaxWidth(), inline = true)
            Route(other, event, Modifier.fillMaxWidth(), inline = true)
        }
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = gap) {
            Route(HomeAction.Contacts, event, Modifier.weight(1f).fillMaxHeight())
            Route(other, event, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun Route(action: HomeAction, event: (HomeEvent) -> Unit, modifier: Modifier, inline: Boolean = false) {
    Surface(
        onClick = { event(action.event) }, modifier = modifier.pressFeedback().semantics { role = Role.Button },
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = SaathSize.lift
    ) {
        val content = @Composable {
            HomeGlyph(action, Modifier.size(SaathSize.routeIcon))
            Text(stringResource(action.label), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        if (inline) {
            Row(
                Modifier.padding(SaathSize.regular),
                horizontalArrangement = Arrangement.spacedBy(SaathSize.medium, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) { content() }
        } else {
            Column(
                Modifier.heightIn(min = SaathSize.route).padding(SaathSize.small),
                verticalArrangement = Arrangement.spacedBy(SaathSize.small, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) { content() }
        }
    }
}

@Preview(showSystemUi = true, locale = "hi", widthDp = 360, heightDp = 800)
@Composable
private fun DailyPreview() {
    SaathTheme { HomeScreen(HomeState(Language.HINDI, BackendState(), directory = HomeDirectory.Saved), {}) }
}

@Preview(showSystemUi = true, locale = "bn", widthDp = 320, heightDp = 640, fontScale = 1.3f,
    uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FirstPersonPreview() {
    SaathTheme { HomeScreen(HomeState(Language.BENGALI, BackendState(), directory = HomeDirectory.Empty), {}) }
}
