package me.enivzoy.anilife.app.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.enivzoy.anilife.app.data.AccountService
import me.enivzoy.anilife.app.data.AniListSync
import me.enivzoy.anilife.app.data.AppSettings
import me.enivzoy.anilife.app.data.MyAnimeListSync
import me.enivzoy.anilife.app.data.TrackingAccount
import me.enivzoy.anilife.app.data.TrackingProfile
import me.enivzoy.anilife.app.data.trackingSettingFor
import me.enivzoy.anilife.app.ui.AniLifeColors
import me.enivzoy.anilife.app.ui.GlassButton
import me.enivzoy.anilife.app.ui.GlassTabBar
import me.enivzoy.anilife.app.ui.PageScrollbar
import me.enivzoy.anilife.app.ui.RemoteImage
import me.enivzoy.anilife.app.ui.hoverScale
import me.enivzoy.anilife.app.ui.liquidGlass
import java.awt.Desktop
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface ProfileState {
    data object Loading : ProfileState
    data object Unlinked : ProfileState
    data class Loaded(val data: UnifiedProfile) : ProfileState
}

data class UnifiedProfile(
    val provider: AccountService,
    val name: String,
    val avatar: String?,
    val banner: String?,
    val joined: String,
    val profileUrl: String,
    val animeCount: Int,
    val watchHours: Int?,
    val meanScore: Double?,
    val statuses: Map<String, Int>,
    val watching: List<WatchingItem>,
)

data class WatchingItem(
    val anime: me.enivzoy.anilife.core.model.AnimeCard,
    val title: String,
    val cover: String?,
    val progressText: String,
    val progress: Float,
)

@Composable
fun ProfileScreen(
    settings: AppSettings,
    onSettingsChange: ((AppSettings) -> AppSettings) -> Unit,
    onOpenAnime: (Long) -> Unit,
) {
    val identity by TrackingAccount.identity.collectAsState()
    val linked by TrackingAccount.linked.collectAsState()
    val malConfigured by MyAnimeListSync.configured.collectAsState()
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<ProfileState>(ProfileState.Loading) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    var tokenText by remember { mutableStateOf("") }
    var showTokenField by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }

    suspend fun loadProfile() {
        error = null
        state = ProfileState.Loading
        val current = TrackingAccount.identity.value
        if (current == null) {
            state = ProfileState.Unlinked
            return
        }
        try {
            state = ProfileState.Loaded(unifiedProfile(TrackingAccount.profile()))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            error = failure.message?.takeIf(String::isNotBlank)
                ?: "Couldn't load your ${current.provider.label} profile."
            state = ProfileState.Unlinked
        }
    }

    LaunchedEffect(identity?.provider, identity?.id, reloadKey) {
        loadProfile()
    }

    Box(Modifier.fillMaxSize()) {
        when (val current = state) {
            ProfileState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AniLifeColors.Primary)
            }

            ProfileState.Unlinked -> UnlinkedProfile(
                malConfigured = malConfigured,
                malClientId = settings.malClientId,
                malRedirectUri = settings.malRedirectUri,
                retryAvailable = identity != null,
                onRetry = { reloadKey++ },
                error = error,
                token = tokenText,
                onTokenChange = { tokenText = it },
                showTokenField = showTokenField,
                connecting = connecting,
                onAniList = {
                    try {
                        AniListSync.beginAuth()
                        showTokenField = true
                    } catch (failure: Throwable) {
                        error = failure.message ?: "Couldn't open AniList sign-in."
                    }
                },
                onAniListToken = {
                    scope.launch {
                        error = null
                        connecting = true
                        try {
                            AniListSync.connect(tokenText)
                            tokenText = ""
                            showTokenField = false
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Throwable) {
                            error = failure.message ?: "AniList sign-in failed."
                        } finally {
                            connecting = false
                        }
                    }
                },
                onSaveMalCredentials = { clientId, redirect ->
                    onSettingsChange {
                        it.copy(malClientId = clientId.trim(), malRedirectUri = redirect.trim())
                    }
                    MyAnimeListSync.configure(clientId, redirect)
                },
                onMal = {
                    scope.launch {
                        error = null
                        connecting = true
                        try {
                            MyAnimeListSync.configure(settings.malClientId, settings.malRedirectUri)
                            if (!MyAnimeListSync.isConfigured()) {
                                error = "Add a MyAnimeList client ID first. It is free at myanimelist.net/apiconfig."
                                return@launch
                            }
                            MyAnimeListSync.connect()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Throwable) {
                            error = failure.message ?: "MyAnimeList sign-in failed."
                        } finally {
                            connecting = false
                        }
                    }
                },
            )

            is ProfileState.Loaded -> LoadedProfile(
                data = current.data,
                linkedProviders = linked,
                tab = tab,
                onTab = { tab = it },
                onProvider = { provider ->
                    onSettingsChange { it.copy(trackingProvider = trackingSettingFor(provider)) }
                },
                error = error,
                onOpenAnime = { anime ->
                    scope.launch {
                        val resolved = TrackingAccount.anilistIdFor(anime)
                        if (resolved != null) {
                            onOpenAnime(resolved)
                        } else {
                            error = "Couldn't find ${anime.title} on AniList."
                        }
                    }
                },
                onRefresh = { reloadKey++ },
                onOpenProfile = { url ->
                    runCatching {
                        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                            Desktop.getDesktop().browse(URI.create(url))
                        } else {
                            throw IllegalStateException("This system cannot open a browser.")
                        }
                    }.onFailure { failure ->
                        error = failure.message ?: "Couldn't open the profile."
                    }
                },
                onLogout = {
                    scope.launch {
                        error = null
                        try {
                            if (current.data.provider == AccountService.ANI_LIST) {
                                AniListSync.disconnect()
                            } else {
                                MyAnimeListSync.disconnect()
                            }
                            state = ProfileState.Unlinked
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Throwable) {
                            error = failure.message ?: "Couldn't sign out."
                        }
                    }
                },
            )
        }
    }
}

private fun unifiedProfile(profile: TrackingProfile) = UnifiedProfile(
    provider = profile.identity.provider,
    name = profile.identity.name,
    avatar = profile.identity.avatar,
    banner = profile.identity.banner,
    joined = joinedLabel(profile.identity.joinedAt ?: 0L),
    profileUrl = profile.identity.profileUrl,
    animeCount = profile.animeCount ?: 0,
    watchHours = profile.watchHours,
    meanScore = profile.meanScore,
    statuses = profile.statuses.mapKeys { it.key.apiValue },
    watching = profile.watching.map { item ->
        WatchingItem(
            anime = item.anime,
            title = item.anime.title,
            cover = item.anime.cover,
            progressText = item.progressText,
            progress = item.progress,
        )
    },
)

@Composable
private fun UnlinkedProfile(
    malConfigured: Boolean,
    malClientId: String,
    malRedirectUri: String,
    retryAvailable: Boolean,
    onRetry: () -> Unit,
    error: String?,
    token: String,
    onTokenChange: (String) -> Unit,
    showTokenField: Boolean,
    connecting: Boolean,
    onAniList: () -> Unit,
    onAniListToken: () -> Unit,
    onSaveMalCredentials: (String, String) -> Unit,
    onMal: () -> Unit,
) {
    var clientId by remember(malClientId) { mutableStateOf(malClientId) }
    var redirectUri by remember(malRedirectUri) { mutableStateOf(malRedirectUri) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(32.dp).widthIn(max = 460.dp).verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(18.dp))
                .background(AniLifeColors.Card)
                .border(1.dp, AniLifeColors.Border, RoundedCornerShape(18.dp))
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Your profile", color = AniLifeColors.Foreground, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(
                "Link an AniList or MyAnimeList account to see your stats and continue watching.",
                color = AniLifeColors.MutedForeground,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            if (retryAvailable) {
                ProfileButton("Retry loading profile", onClick = onRetry, modifier = Modifier.fillMaxWidth())
            }
            ProfileButton("Link AniList", onClick = onAniList, modifier = Modifier.fillMaxWidth())
            if (showTokenField) {
                Text(
                    "After approving in your browser, paste the access token from the redirect URL.",
                    color = AniLifeColors.MutedForeground,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = onTokenChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("AniList access token or redirect URL") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                ProfileButton(
                    "Save Token",
                    onClick = onAniListToken,
                    enabled = token.isNotBlank() && !connecting,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(4.dp))
            ProfileButton("Link MAL", onClick = onMal, enabled = malConfigured && !connecting, modifier = Modifier.fillMaxWidth())
            if (!malConfigured) {
                Text(
                    "MyAnimeList needs a client ID. Register a free app at myanimelist.net/apiconfig " +
                        "with the redirect URI below, then paste the client ID here.",
                    color = AniLifeColors.MutedForeground,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                )
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("MyAnimeList client ID") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = redirectUri,
                    onValueChange = { redirectUri = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Redirect URI (must match the MAL app)") },
                    placeholder = { Text(MyAnimeListSync.DEFAULT_REDIRECT) },
                    singleLine = true,
                )
                ProfileButton(
                    "Save MyAnimeList settings",
                    onClick = { onSaveMalCredentials(clientId, redirectUri) },
                    enabled = clientId.isNotBlank() && !connecting,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            error?.let { Text(it, color = AniLifeColors.Destructive, fontSize = 12.sp, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
private fun LoadedProfile(
    data: UnifiedProfile,
    linkedProviders: Set<AccountService>,
    tab: Int,
    onTab: (Int) -> Unit,
    onProvider: (AccountService) -> Unit,
    error: String?,
    onOpenAnime: (me.enivzoy.anilife.core.model.AnimeCard) -> Unit,
    onRefresh: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onLogout: () -> Unit,
) {
    val scrollState = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().verticalScroll(scrollState)) {
        Box(Modifier.fillMaxWidth().height(220.dp).background(AniLifeColors.SurfaceVariant)) {
            RemoteImage(
                url = data.banner,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                placeholderColor = AniLifeColors.SurfaceVariant,
            )
            RemoteImage(
                url = data.avatar,
                contentDescription = data.name,
                modifier = Modifier.align(Alignment.BottomStart)
                    .padding(start = 24.dp)
                    .offset(y = 60.dp)
                    .size(120.dp)
                    .clip(CircleShape)
                    .border(4.dp, AniLifeColors.Primary, CircleShape),
                placeholderColor = AniLifeColors.SurfaceVariant,
            )
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(68.dp))
            Text(data.name, color = AniLifeColors.Foreground, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            val platformLine = listOfNotNull(
                data.provider.label,
                data.joined.takeIf(String::isNotBlank)?.let { "Joined $it" },
            ).joinToString(" · ")
            Text(platformLine, color = AniLifeColors.MutedForeground, fontSize = 13.sp)
            if (linkedProviders.size > 1) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Profile source", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
                    linkedProviders.sortedBy { it.ordinal }.forEach { provider ->
                        FilterChip(
                            selected = data.provider == provider,
                            onClick = { onProvider(provider) },
                            label = { Text(provider.label, fontSize = 12.sp) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProfileButton("View profile", onClick = { onOpenProfile(data.profileUrl) })
                ProfileButton("Refresh", onClick = onRefresh)
                ProfileButton("Logout", onClick = onLogout, danger = true)
            }
            error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = AniLifeColors.Destructive, fontSize = 12.sp)
            }
            Spacer(Modifier.height(20.dp))
            GlassTabBar(
                labels = listOf("Overview", "Stats", "Activity"),
                selectedIndex = tab,
                onSelect = onTab,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
            when (tab) {
                0 -> OverviewTab(data, onOpenAnime)
                1 -> StatsTab(data)
                2 -> ActivityTab()
            }
            Spacer(Modifier.height(32.dp))
        }
    }
        PageScrollbar(scrollState, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun OverviewTab(data: UnifiedProfile, onOpenAnime: (me.enivzoy.anilife.core.model.AnimeCard) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        StatCards(data)
        Text("List status", color = AniLifeColors.Foreground, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        StatusSegments(data.statuses)
        Text("Continue watching", color = AniLifeColors.Foreground, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (data.watching.isEmpty()) {
            Text("Nothing in progress right now.", color = AniLifeColors.MutedForeground, fontSize = 13.sp)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(data.watching, key = { it.anime.id.takeIf { id -> id > 0L } ?: -(it.anime.malId ?: 0L) }) { item ->
                    WatchingCard(item) { onOpenAnime(item.anime) }
                }
            }
        }
    }
}

@Composable
private fun StatCards(data: UnifiedProfile) {
    val labels = buildList {
        add("${data.animeCount} Anime")
        data.watchHours?.let { add("$it h Watch time") }
        data.meanScore?.let { add("${String.format(Locale.ENGLISH, "%.1f", it)} Mean score") }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        labels.forEach { label ->
            Card(
                modifier = Modifier.weight(1f).liquidGlass(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = AniLifeColors.Card, contentColor = AniLifeColors.Foreground),
            ) {
                Text(
                    label,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 18.dp),
                    color = AniLifeColors.Foreground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun StatusSegments(statuses: Map<String, Int>) {
    val counts = statusCounts(statuses)
    val total = counts.values.sum()
    if (total == 0) {
        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(6.dp)).background(AniLifeColors.Border))
    } else {
        Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(6.dp))) {
            statusOrder.forEach { bucket ->
                val count = counts[bucket.label] ?: 0
                if (count > 0) {
                    Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(bucket.color))
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    StatusLegend(counts)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusLegend(counts: Map<String, Int>) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        statusOrder.forEach { bucket ->
            val count = counts[bucket.label] ?: 0
            if (count > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(bucket.color))
                    Text("${bucket.label} $count", color = AniLifeColors.MutedForeground, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun StatsTab(data: UnifiedProfile) {
    val counts = statusCounts(data.statuses)
    Column(Modifier.fillMaxWidth().padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Status breakdown", color = AniLifeColors.Foreground, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        statusOrder.forEach { bucket ->
            val count = counts[bucket.label] ?: 0
            if (count > 0) {
                Card(
                    modifier = Modifier.fillMaxWidth().liquidGlass(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = AniLifeColors.Card, contentColor = AniLifeColors.Foreground),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(bucket.color))
                        Spacer(Modifier.width(12.dp))
                        Text(bucket.label, Modifier.weight(1f), color = AniLifeColors.Foreground, fontSize = 14.sp)
                        Text("$count", color = AniLifeColors.MutedForeground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (counts.values.sum() == 0) {
            Text("No list statistics yet.", color = AniLifeColors.MutedForeground, fontSize = 13.sp)
        }
    }
}

@Composable
private fun ActivityTab() {
    Box(
        Modifier.fillMaxWidth().padding(top = 24.dp).height(160.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AniLifeColors.SurfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "No recent activity yet.",
            color = AniLifeColors.MutedForeground,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun WatchingCard(item: WatchingItem, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Card(
        modifier = Modifier.width(180.dp)
            .pointerHoverIcon(PointerIcon.Hand)
            .hoverScale()
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = AniLifeColors.Card, contentColor = AniLifeColors.Foreground),
    ) {
        Box(Modifier.fillMaxWidth().height(110.dp).background(AniLifeColors.SurfaceVariant)) {
            RemoteImage(
                url = item.cover,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
                placeholderColor = AniLifeColors.SurfaceVariant,
            )
        }
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                item.title,
                color = AniLifeColors.Foreground,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(item.progressText, color = AniLifeColors.MutedForeground, fontSize = 11.sp, maxLines = 1)
            LinearProgressIndicator(
                progress = { item.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = AniLifeColors.Primary,
                trackColor = AniLifeColors.Border,
            )
        }
    }
}

@Composable
private fun ProfileButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    GlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        accent = !danger,
        danger = danger,
        shape = RoundedCornerShape(10.dp),
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

private data class StatusBucket(val label: String, val color: Color)

private val statusOrder = listOf(
    StatusBucket("Watching", Color(0xFF60A5FA)),
    StatusBucket("Completed", Color(0xFF4ADE80)),
    StatusBucket("Planned", Color(0xFF9CA3AF)),
    StatusBucket("Paused", Color(0xFFFBBF24)),
    StatusBucket("Dropped", Color(0xFFF87171)),
)

private fun statusCounts(statuses: Map<String, Int>): Map<String, Int> {
    val counts = statusOrder.associate { it.label to 0 }.toMutableMap()
    statuses.forEach { (key, count) ->
        val label = when (key.trim().uppercase(Locale.ROOT)) {
            "CURRENT", "REPEATING", "WATCHING" -> "Watching"
            "COMPLETED" -> "Completed"
            "PLANNING", "PLANNED", "PLAN_TO_WATCH" -> "Planned"
            "PAUSED", "ON_HOLD" -> "Paused"
            "DROPPED" -> "Dropped"
            else -> return@forEach
        }
        counts[label] = (counts[label] ?: 0) + count.coerceAtLeast(0)
    }
    return counts
}
private fun joinedLabel(epochSeconds: Long): String {
    if (epochSeconds <= 0L) return ""
    return runCatching {
        Instant.ofEpochSecond(epochSeconds)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.ENGLISH))
    }.getOrDefault("")
}

private fun urlPart(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)
