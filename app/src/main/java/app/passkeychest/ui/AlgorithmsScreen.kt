package app.passkeychest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.passkeychest.R
import app.passkeychest.crypto.AlgorithmOption
import app.passkeychest.crypto.AlgorithmPriority
import app.passkeychest.crypto.AlgorithmTier

/**
 * Ranks the signature algorithms for new passkeys. Each change is saved at once; the provider
 * reads the ranking when a site asks for a passkey.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlgorithmsScreen(wood: WoodPalette?, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var order by remember { mutableStateOf(AlgorithmPriority.load(context)) }
    fun update(new: List<AlgorithmOption>) {
        order = new
        AlgorithmPriority.save(context, new)
    }
    fun move(from: Int, to: Int) = update(order.toMutableList().apply { add(to, removeAt(from)) })

    Box(Modifier.fillMaxSize()) {
        if (wood != null) Box(Modifier.fillMaxSize().chestInterior(wood))
        Scaffold(
            containerColor = if (wood != null) Color.Transparent else MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = woodTopBarColors(wood),
                    title = { WoodTitle(stringResource(R.string.settings_algorithm_priority), wood) },
                    navigationIcon = {
                        IconButton(onClick = onBack) { TopBarIcon(R.drawable.ic_arrow_back, stringResource(R.string.settings_back), wood) }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.settings_algorithms_intro),
                    // One solid brass tone: the brass gradient spans the whole block, so on a
                    // paragraph it would turn the first line pale and the rest gold.
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).woodTextRelief(wood),
                )
                // Why the curves rank where they do; 16 dp apart like the disclaimer's paragraphs.
                Text(
                    stringResource(R.string.settings_algorithms_findings),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).woodTextRelief(wood),
                )
                Section(stringResource(R.string.settings_algorithms_section_order), wood, seed = 63.2f) {
                    order.forEachIndexed { i, option ->
                        Tile(wood) {
                            AlgorithmRow(
                                wood, i + 1, option,
                                canUp = i > 0, canDown = i < order.lastIndex,
                                onUp = { move(i, i - 1) }, onDown = { move(i, i + 1) },
                            )
                        }
                    }
                }
                Section(stringResource(R.string.settings_algorithms_section_default), wood, seed = 71.4f) {
                    Item(wood, R.drawable.ic_autorenew, stringResource(R.string.settings_algorithms_reset),
                        stringResource(R.string.settings_algorithms_reset_summary),
                        enabled = order != AlgorithmOption.DEFAULT, onClick = { update(AlgorithmOption.DEFAULT) })
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** A Material tile, like the settings items; on a plank, nothing. */
@Composable
private fun Tile(wood: WoodPalette?, content: @Composable () -> Unit) {
    if (wood != null) content()
    else Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) { content() }
}

/**
 * The tier an algorithm belongs to, as a small pill after its name, in gold, silver or bronze.
 * Wood: a raised metal plate like the atom and chip on the passkey planks. Material: the same
 * metals, flat.
 */
@Composable
private fun TierBadge(wood: WoodPalette?, tier: AlgorithmTier) {
    val label = stringResource(tier.labelRes)
    if (wood != null) {
        MetalPlate(label, tier.metal)
        return
    }
    val metal = tier.metal
    Box(
        // A quarter of the way down the polished face, and halfway for silver, whose lightest
        // tone is about the grey of the tile.
        Modifier.background(lerp(metal.light, metal.mid, if (metal == Silver) 0.5f else 0.25f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(label, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall.copy(color = metal.ink))
    }
}

/** A polished metal: face gradient from [highlight] to [dark], side wall from [wallTop] to [wallFoot], engraved [ink]. */
private class Metal(
    val highlight: Color, val light: Color, val mid: Color, val dark: Color,
    val wallTop: Color, val wallFoot: Color, val ink: Color,
)

private val Gold = Metal(Color(0xFFFFF4C8), Color(0xFFF6D56C), Color(0xFFD5A62E), Color(0xFF9C7416),
    Color(0xFF8A6512), Color(0xFF4E3808), Color(0xFF4A3505))
private val Silver = Metal(SilverHighlight, SilverLight, SilverMid, SilverDark, SilverWallTop, SilverWallFoot, SilverWallFoot)
private val AlgorithmTier.metal: Metal
    get() = when (this) {
        AlgorithmTier.PostQuantum -> Gold
        AlgorithmTier.Classical -> Silver
        AlgorithmTier.Legacy -> Bronze
    }

// As light as the planks' tan but redder, toward copper, so the plate stands apart from the wood.
private val Bronze = Metal(Color(0xFFFACEB1), Color(0xFFDF986A), Color(0xFFB4653A), Color(0xFF814121),
    Color(0xFF763C1C), Color(0xFF401D0C), Color(0xFF3C1B0A))

/**
 * A pill of polished [metal] raised off the plank, drawn like the silver atom and chip: a cast
 * shadow, a side wall in a darker shade, and a diagonal light-to-dark face with a sheen.
 */
@Composable
private fun MetalPlate(label: String, metal: Metal) {
    val lean = LocalReliefLean.current
    // The atom's wall, scaled from its 40 dp to the plate's height.
    val depth = (ICON_DEPTH_DP * 0.5f).dp
    Box(
        Modifier
            .drawBehind {
                val r = size.height / 2
                raised(Offset.Zero, size, r, depth.toPx(), metal.wallTop, metal.wallFoot, unit = 0.5.dp.toPx(), lean = lean()) {
                    drawRoundRect(
                        Brush.linearGradient(listOf(metal.highlight, metal.light, metal.mid, metal.dark), Offset.Zero, Offset(size.width, size.height * 3)),
                        cornerRadius = CornerRadius(r),
                    )
                    drawRoundRect(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent, Color.White.copy(alpha = 0.25f), Color.Transparent),
                        ),
                        cornerRadius = CornerRadius(r),
                    )
                }
            }
            .graphicsLayer { translationY = depth.toPx() * (0.5f - lean()) }
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(label, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall.copy(color = metal.ink))
    }
}

@Composable
private fun AlgorithmRow(
    wood: WoodPalette?, rank: Int, option: AlgorithmOption,
    canUp: Boolean, canDown: Boolean, onUp: () -> Unit, onDown: () -> Unit,
) {
    val t = wood?.onPlank()
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        // Rank and arrows centred on the text, also when the summary wraps to a second line.
        verticalAlignment = Alignment.CenterVertically,
        leadingContent = {
            Text(
                "$rank",
                style = t?.style(MaterialTheme.typography.titleLarge)
                    ?: MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.primary),
                textAlign = TextAlign.Center,
                modifier = Modifier.width(24.dp).woodTextRelief(t),
            )
        },
        supportingContent = {
            Text(stringResource(option.summaryRes),
                style = t?.style(MaterialTheme.typography.bodyMedium, secondary = true)
                    ?: MaterialTheme.typography.bodyMedium.copy(color = secondary),
                modifier = Modifier.woodTextRelief(t))
        },
        trailingContent = {
            // The buttons' touch area and the arrows' own empty space leave a wider gap on the right
            // than the rank number has on the left; this evens the two out.
            Row(Modifier.offset(x = 5.5.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onUp, enabled = canUp) {
                    WoodIcon(R.drawable.ic_arrow_upward, stringResource(R.string.settings_algorithms_move_up, option.label), wood, secondary = true, alpha = if (canUp) 1f else 0.3f)
                }
                IconButton(onClick = onDown, enabled = canDown) {
                    WoodIcon(R.drawable.ic_arrow_downward, stringResource(R.string.settings_algorithms_move_down, option.label), wood, secondary = true, alpha = if (canDown) 1f else 0.3f)
                }
            }
        },
    ) {
        // The badge goes under the name when both don't fit on one line, as with large text.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(option.label,
                style = t?.style(MaterialTheme.typography.bodyLarge)
                    ?: MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.woodTextRelief(t))
            TierBadge(wood, option.tier)
        }
    }
}
