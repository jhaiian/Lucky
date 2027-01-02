package com.jhaiian.lucky.ui.settings

import android.content.Context
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeviceHub
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.ui.components.IconTileIcon
import com.jhaiian.lucky.ui.components.LuckyCard
import com.jhaiian.lucky.ui.components.LuckyIconButton
import com.jhaiian.lucky.ui.components.RowArrow
import com.jhaiian.lucky.ui.components.RowDivider
import com.jhaiian.lucky.ui.glass.GlassLook
import com.jhaiian.lucky.ui.glass.GlassSurface
import com.jhaiian.lucky.ui.glass.luckySurface
import com.jhaiian.lucky.ui.glass.rememberGlassLook
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import com.jhaiian.lucky.update.UpdateChecker
import java.text.Normalizer
import java.util.Locale

class SettingsHit(
    val title: String,
    val breadcrumb: String,
    val description: String,
    val page: SettingsPage,
    val sectionKey: String
)

class SettingsSearchResult(val hits: List<SettingsHit>, val partial: Boolean, val words: List<String>) {
    companion object {
        val Empty = SettingsSearchResult(emptyList(), false, emptyList())
    }
}

internal class SearchFolded(val text: String, val map: IntArray)

internal class SearchField(val folded: String, val tokens: List<String>, val compact: String, val weight: Float)

internal class SearchDoc(val hit: SettingsHit, val title: String, val subtitle: String, val fields: List<SearchField>)

private val combiningMarks = Regex("\\p{Mn}+")
private val formatArgs = Regex("%(\\d+\\$)?[sdf]")
private val spaces = Regex(" +")

internal fun fold(source: String): SearchFolded {
    val out = StringBuilder(source.length)
    val map = ArrayList<Int>(source.length)
    var index = 0
    while (index < source.length) {
        val codePoint = source.codePointAt(index)
        val count = Character.charCount(codePoint)
        val piece = Normalizer.normalize(source.substring(index, index + count), Normalizer.Form.NFD)
            .replace(combiningMarks, "")
            .lowercase(Locale.ROOT)
        for (ch in piece) {
            out.append(if (ch.isLetterOrDigit() || Character.getType(ch) == Character.COMBINING_SPACING_MARK.toInt()) ch else ' ')
            map.add(index)
        }
        index += count
    }
    return SearchFolded(out.toString(), map.toIntArray())
}

private fun foldText(source: String): String = fold(source).text.replace(spaces, " ").trim()

private fun isCjk(ch: Char): Boolean = Character.isIdeographic(ch.code) ||
    Character.UnicodeScript.of(ch.code).let {
        it == Character.UnicodeScript.HIRAGANA || it == Character.UnicodeScript.KATAKANA || it == Character.UnicodeScript.HANGUL ||
            it == Character.UnicodeScript.THAI
    }

private fun field(text: String, weight: Float): SearchField? {
    val folded = foldText(text.replace(formatArgs, " "))
    if (folded.isEmpty()) return null
    val tokens = folded.split(' ').filter { it.isNotEmpty() }
    return SearchField(folded, tokens, folded.replace(" ", ""), weight)
}

private fun editDistance(a: String, b: String, limit: Int): Int {
    if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
    var previous2 = IntArray(b.length + 1)
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        var rowMin = current[0]
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            var value = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                value = minOf(value, previous2[j - 2] + 1)
            }
            current[j] = value
            if (value < rowMin) rowMin = value
        }
        if (rowMin > limit) return limit + 1
        val recycled = previous2
        previous2 = previous
        previous = current
        current = recycled
    }
    return previous[b.length]
}

private fun typoMatch(word: String, token: String): Boolean {
    if (word.length < 4 || token.length < word.length - 1) return false
    val limit = if (word.length <= 5) 1 else 2
    if (word[0] != token[0] && word.length < 6) return false
    if (editDistance(word, token, limit) <= limit) return true
    return token.length > word.length && editDistance(word, token.take(word.length), limit) <= limit
}

private fun quality(word: String, field: SearchField, allowTypos: Boolean): Float {
    var best = 0f
    for (token in field.tokens) {
        val value = when {
            token == word -> 1f
            token.startsWith(word) -> if (word.length >= 2 || token.length <= 2) 0.82f else 0.45f
            word.length >= 3 && token.contains(word) -> 0.58f
            allowTypos && typoMatch(word, token) -> 0.46f
            else -> 0f
        }
        if (value > best) {
            best = value
            if (best == 1f) break
        }
    }
    if (best < 0.55f && word.length >= 4 && field.compact.contains(word)) best = 0.55f
    if (best < 0.75f && word.any(::isCjk) && field.folded.contains(word)) best = 0.75f
    return best
}

class SettingsSearchEngine private constructor(
    private val docs: List<SearchDoc>,
    private val aliases: List<Set<String>>
) {
    private fun expansions(word: String): Set<String> {
        val out = HashSet<String>()
        val cjk = word.any(::isCjk)
        for (group in aliases) {
            val hit = group.any { term ->
                term == word || (word.length >= 3 && term.startsWith(word)) || (cjk && term.length >= 2 && word.contains(term))
            }
            if (hit) out.addAll(group)
        }
        out.remove(word)
        return out
    }

    private fun wordScore(doc: SearchDoc, word: String, alternates: Set<String>): Float {
        var best = 0f
        for (field in doc.fields) {
            val direct = quality(word, field, allowTypos = true) * field.weight
            if (direct > best) best = direct
        }
        if (alternates.isNotEmpty()) {
            for (field in doc.fields) {
                for (term in alternates) {
                    val viaAlias = quality(term, field, allowTypos = false) * field.weight * 0.7f
                    if (viaAlias > best) best = viaAlias
                }
            }
        }
        return best
    }

    fun search(query: String): SettingsSearchResult {
        val phrase = foldText(query)
        if (phrase.isEmpty()) return SettingsSearchResult.Empty
        val words = phrase.split(' ').filter { it.isNotEmpty() }.distinct()
        val alternates = words.associateWith { expansions(it) }
        val full = ArrayList<Pair<SearchDoc, Float>>()
        val near = ArrayList<Pair<SearchDoc, Float>>()
        for (doc in docs) {
            var total = 0f
            var matched = 0
            for (word in words) {
                val score = wordScore(doc, word, alternates.getValue(word))
                if (score > 0f) {
                    matched++
                    total += score
                }
            }
            if (matched == 0) continue
            total += when {
                doc.title == phrase -> 8f
                doc.title.startsWith(phrase) -> 4f
                doc.title.contains(phrase) -> 2f
                doc.subtitle.contains(phrase) -> 1f
                else -> 0f
            }
            total -= doc.title.length * 0.004f
            if (matched == words.size) full.add(doc to total)
            else if (words.size >= 2 && matched >= words.size - 1) near.add(doc to total * 0.6f)
        }
        val partial = full.isEmpty()
        val chosen = if (partial) near else full
        val hits = chosen.sortedByDescending { it.second }.take(50).map { it.first.hit }
        return SettingsSearchResult(hits, partial && hits.isNotEmpty(), words)
    }

    companion object {
        private fun breadcrumbRes(entry: SettingsEntry): List<Int> {
            val ancestors = generateSequence(entry.page.parent) { it.parent }.toList().reversed().map { it.titleRes }
            if (entry.sectionKey.isEmpty()) return ancestors.ifEmpty { listOf(R.string.settings_title) }
            return buildList {
                addAll(ancestors)
                add(entry.page.titleRes)
                if (entry.sectionRes != 0) add(entry.sectionRes)
            }
        }

        private fun aliasGroups(context: Context): List<Set<String>> =
            context.resources.getStringArray(R.array.settings_search_aliases).map { line ->
                line.split(',').flatMap { foldText(it).split(' ') }.filter { it.isNotEmpty() }.toSet()
            }.filter { it.size > 1 }

        fun build(context: Context, glass: GlassLook): SettingsSearchEngine {
            val english = context.createConfigurationContext(
                Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) }
            )
            val englishUi = context.resources.configuration.locales[0].language == Locale.ENGLISH.language
            val docs = (SettingsIndex + liquidGlassIndex(glass))
                .filter { UpdateChecker.supported || it.page != SettingsPage.UPDATES }
                .map { entry ->
                    val title = context.getString(entry.titleRes)
                    val subtitle = if (entry.subtitleRes != 0) context.getString(entry.subtitleRes).replace(formatArgs, "").trim() else ""
                    val crumbRes = breadcrumbRes(entry)
                    val crumbs = crumbRes.map { context.getString(it) }.distinct()
                    val fields = mutableListOf<SearchField?>(
                        field(title, 3f),
                        field(subtitle, 1.3f),
                        field(crumbs.joinToString(" "), 0.9f)
                    )
                    if (!englishUi) {
                        fields += field(english.getString(entry.titleRes), 2.2f)
                        if (entry.subtitleRes != 0) fields += field(english.getString(entry.subtitleRes), 0.9f)
                        fields += field(crumbRes.joinToString(" ") { english.getString(it) }, 0.7f)
                    }
                    SearchDoc(
                        hit = SettingsHit(title, crumbs.joinToString(" › "), subtitle, entry.page, entry.sectionKey),
                        title = foldText(title),
                        subtitle = foldText(subtitle),
                        fields = fields.filterNotNull()
                    )
                }
                .distinctBy { Triple(it.hit.title, it.hit.page, it.hit.sectionKey) }
            val aliases = if (englishUi) aliasGroups(context) else aliasGroups(context) + aliasGroups(english)
            return SettingsSearchEngine(docs, aliases)
        }
    }
}

@Composable
internal fun rememberSettingsSearchEngine(): SettingsSearchEngine {
    val context = LocalContext.current
    val locales = LocalConfiguration.current.locales.toLanguageTags()
    val glass = rememberGlassLook()
    return remember(context, locales, glass) { SettingsSearchEngine.build(context, glass) }
}

private fun highlighted(text: String, words: List<String>, style: SpanStyle): AnnotatedString {
    val folded = fold(text)
    val marks = BooleanArray(text.length)
    for (word in words) {
        if (word.isEmpty()) continue
        var from = folded.text.indexOf(word)
        while (from >= 0) {
            val atStart = from == 0 || folded.text[from - 1] == ' '
            if (atStart || word.length >= 3 || word.any(::isCjk)) {
                val start = folded.map[from]
                val lastSource = folded.map[from + word.length - 1]
                val end = lastSource + Character.charCount(text.codePointAt(lastSource))
                for (i in start until end.coerceAtMost(text.length)) marks[i] = true
            }
            from = folded.text.indexOf(word, from + 1)
        }
    }
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            val on = marks[i]
            var j = i
            while (j < text.length && marks[j] == on) j++
            if (on) withStyle(style) { append(text.substring(i, j)) } else append(text.substring(i, j))
            i = j
        }
    }
}

private fun iconFor(page: SettingsPage): ImageVector = when (page) {
    SettingsPage.LOOK_AND_FEEL -> Icons.Rounded.Palette
    SettingsPage.CUSTOM_THEMES -> Icons.Rounded.Brush
    SettingsPage.LIQUID_GLASS -> Icons.Rounded.BubbleChart
    SettingsPage.PLAYBACK -> Icons.Rounded.PlayCircle
    SettingsPage.AUDIO -> Icons.Rounded.GraphicEq
    SettingsPage.PLAYER -> Icons.Rounded.SmartDisplay
    SettingsPage.PROFILES -> Icons.Rounded.SettingsSuggest
    SettingsPage.PLAYER_LOOK -> Icons.Rounded.Style
    SettingsPage.GESTURES -> Icons.Rounded.TouchApp
    SettingsPage.SCREEN_CALIBRATION -> Icons.Rounded.Tune
    SettingsPage.LIBRARY -> Icons.Rounded.VideoLibrary
    SettingsPage.WATCH_HISTORY -> Icons.Rounded.History
    SettingsPage.TORRENTS -> Icons.Rounded.DeviceHub
    SettingsPage.UPDATES -> Icons.Rounded.SystemUpdate
    SettingsPage.CRASH_LOGS -> Icons.Rounded.BugReport
    SettingsPage.ABOUT -> Icons.Rounded.Info
    SettingsPage.SUPPORT -> Icons.Rounded.VolunteerActivism
}

@Composable
internal fun SettingsSearchField(state: TextFieldState, onSubmit: () -> Unit) {
    val colors = LocalLuckyColors.current
    Box(
        Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .luckySurface(GlassSurface.TOP_BARS, RoundedCornerShape(26.dp), colors.cardBackground)
                .padding(start = 18.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(22.dp))
            Box(
                Modifier
                    .weight(1f)
                    .padding(start = 12.dp)
            ) {
                if (state.text.isEmpty()) {
                    Text(
                        stringResource(R.string.settings_search_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    state = state,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = KeyboardActionHandler { onSubmit() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            AnimatedVisibility(visible = state.text.isNotEmpty(), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                LuckyIconButton(onClick = { state.clearText() }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.search_clear), tint = colors.secondaryText)
                }
            }
        }
    }
}

@Composable
internal fun SettingsSearchResults(result: SettingsSearchResult, onOpen: (SettingsHit) -> Unit) {
    val colors = LocalLuckyColors.current
    val matchStyle = SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)
    Column(modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
        if (result.hits.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp)
            ) {
                Icon(Icons.Rounded.SearchOff, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(56.dp))
                Text(
                    text = stringResource(R.string.settings_search_empty),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 16.dp)
                )
                Text(
                    text = stringResource(R.string.settings_search_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.secondaryText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        } else {
            Text(
                text = if (result.partial) {
                    stringResource(R.string.settings_search_closest)
                } else {
                    pluralStringResource(R.plurals.settings_search_results, result.hits.size, result.hits.size)
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = colors.secondaryText,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 10.dp)
            )
            LuckyCard {
                result.hits.forEachIndexed { index, hit ->
                    if (index > 0) RowDivider()
                    val title = remember(hit, result.words, matchStyle) { highlighted(hit.title, result.words, matchStyle) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(hit) }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        IconTileIcon(iconFor(hit.page))
                        Column(modifier = Modifier.weight(1f).padding(start = 14.dp, end = 8.dp)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurface,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = hit.breadcrumb,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            if (hit.description.isNotEmpty()) {
                                Text(
                                    text = hit.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.secondaryText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                        RowArrow()
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}
