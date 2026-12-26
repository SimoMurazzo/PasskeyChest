package app.passkeychest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.passkeychest.R

/** A license whose full text ships in res/raw, or, for data with no license text, only a note. */
internal enum class License(@StringRes val label: Int, @RawRes val text: Int?, @StringRes val note: Int? = null) {
    APACHE_2_0(R.string.settings_license_apache_2_0, R.raw.license_apache_2_0),
    BOUNCY_CASTLE(R.string.settings_license_bouncy_castle, R.raw.license_bouncycastle),
    CHECKER_FRAMEWORK_MIT(R.string.settings_license_mit, R.raw.license_checker_framework),
    UNLICENSE(R.string.settings_license_unlicense, R.raw.license_unlicense),
    CC0_1_0(R.string.settings_license_cc0_1_0, R.raw.license_cc0_1_0),
    CC_BY_3_0_US(R.string.settings_license_cc_by_3_0_us, null, R.string.settings_license_cc_by_3_0_us_note),
    PAROLEITALIANE_MIT(R.string.settings_license_mit, R.raw.license_paroleitaliane),
    PUBLISHED_BY_GOOGLE(R.string.settings_license_public_data, null, R.string.settings_license_public_data_note),
}

/**
 * Everything third-party that ships in the APK. Keep in step with the runtime dependencies
 * (`./gradlew :app:dependencies --configuration releaseRuntimeClasspath`) when adding one.
 * AndroidX is listed once, for all its libraries.
 */
internal class Credit(
    /** Identifies the credit; shown as is unless [nameRes] gives a translated name. */
    val name: String,
    val by: String,
    @StringRes val usedFor: Int,
    val license: License,
    @StringRes val nameRes: Int? = null,
)

/** The name to show, translated where it is a description rather than a proper name. */
@Composable
private fun Credit.displayName(): String = nameRes?.let { stringResource(it) } ?: name

internal val LIBRARY_CREDITS = listOf(
    Credit("AndroidX (Jetpack)", "Google", R.string.settings_credit_androidx_used_for, License.APACHE_2_0),
    Credit("Kotlin standard library, kotlinx.coroutines, kotlinx.serialization, atomicfu", "JetBrains", R.string.settings_credit_kotlin_used_for, License.APACHE_2_0),
    Credit("JetBrains Java Annotations", "JetBrains", R.string.settings_credit_nullability_used_for, License.APACHE_2_0),
    Credit("Guava", "Google", R.string.settings_credit_guava_used_for, License.APACHE_2_0),
    Credit("Dagger", "The Dagger authors", R.string.settings_credit_dagger_used_for, License.APACHE_2_0),
    Credit("javax.inject and jakarta.inject", "The JSR-330 authors, Eclipse Foundation", R.string.settings_credit_inject_used_for, License.APACHE_2_0),
    Credit("Error Prone, J2ObjC, AutoValue and JSR-305 annotations", "Google and the FindBugs authors", R.string.settings_credit_errorprone_used_for, License.APACHE_2_0),
    Credit("Checker Framework qualifiers", "The Checker Framework developers", R.string.settings_credit_checker_used_for, License.CHECKER_FRAMEWORK_MIT),
    Credit("JSpecify", "The JSpecify authors", R.string.settings_credit_nullability_used_for, License.APACHE_2_0),
    Credit("ZXing", "The ZXing authors", R.string.settings_credit_zxing_used_for, License.APACHE_2_0),
    Credit("Bouncy Castle", "The Legion of the Bouncy Castle", R.string.settings_credit_bouncycastle_used_for, License.BOUNCY_CASTLE),
    Credit("CBOR (Java)", "Peter O.", R.string.settings_credit_cbor_used_for, License.UNLICENSE),
    Credit("Numbers and DataUtilities", "Peter O.", R.string.settings_credit_numbers_used_for, License.CC0_1_0),
)

internal val DATA_CREDITS = listOf(
    Credit("EFF large wordlist", "Electronic Frontier Foundation", R.string.settings_credit_eff_used_for, License.CC_BY_3_0_US),
    Credit("paroleitaliane", "Francesco Napoletano", R.string.settings_credit_diceware_it_used_for, License.PAROLEITALIANE_MIT),
    Credit("Privileged browsers list", "Google", R.string.settings_credit_privileged_used_for, License.PUBLISHED_BY_GOOGLE,
        nameRes = R.string.settings_credit_privileged_name),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreditsScreen(wood: WoodPalette?, onBack: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = LIBRARY_CREDITS.plus(DATA_CREDITS).firstOrNull { it.name == open }
    BackHandler { if (selected != null) open = null else onBack() }
    // Kept outside the animation so returning from a license restores the list where it was.
    val listScroll = rememberScrollState()

    AnimatedContent(targetState = selected, transitionSpec = { screenSlide(forward = targetState != null) }, label = "credits") { selected ->
    Box(Modifier.fillMaxSize()) {
        if (wood != null) Box(Modifier.fillMaxSize().chestInterior(wood))
        Scaffold(
            containerColor = if (wood != null) Color.Transparent else MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = woodTopBarColors(wood),
                    title = { WoodTitle(stringResource(selected?.license?.label ?: R.string.settings_credits), wood) },
                    navigationIcon = {
                        IconButton(onClick = { if (selected != null) open = null else onBack() }) {
                            TopBarIcon(R.drawable.ic_arrow_back, stringResource(R.string.settings_back), wood)
                        }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(if (selected == null) listScroll else rememberScrollState())) {
                if (selected != null) LicenseText(selected, wood)
                else {
                    Text(
                        stringResource(R.string.settings_credits_intro),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).woodTextRelief(wood),
                    )
                    Section(stringResource(R.string.settings_credits_section_libraries), wood, seed = 17.4f) {
                        LIBRARY_CREDITS.forEach { CreditRow(it, wood) { open = it.name } }
                    }
                    Section(stringResource(R.string.settings_credits_section_data), wood, seed = 52.8f) {
                        DATA_CREDITS.forEach { CreditRow(it, wood) { open = it.name } }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
    }
}

@Composable
private fun CreditRow(c: Credit, wood: WoodPalette?, onClick: () -> Unit) {
    val onPlank = wood?.onPlank()
    val titleStyle = onPlank?.style(MaterialTheme.typography.bodyLarge)
        ?: MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
    val summaryStyle = onPlank?.style(MaterialTheme.typography.bodyMedium, secondary = true)
        ?: MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val row = @Composable {
        ListItem(
            modifier = Modifier.clickable(onClick = onClick),
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            supportingContent = {
                Column {
                    Text("${c.by} · ${stringResource(c.license.label)}", style = summaryStyle, modifier = Modifier.woodTextRelief(onPlank))
                    Text(stringResource(c.usedFor), style = summaryStyle, modifier = Modifier.woodTextRelief(onPlank))
                }
            },
        ) { Text(c.displayName(), style = titleStyle, modifier = Modifier.woodTextRelief(onPlank)) }
    }
    if (wood == null) Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) { row() }
    else row()
}

@Composable
private fun LicenseText(c: Credit, wood: WoodPalette?) {
    val resources = LocalResources.current
    val note = c.license.note?.let { stringResource(it) }.orEmpty()
    val body = remember(c.license, note) {
        c.license.text?.let { id -> reflow(resources.openRawResource(id).bufferedReader().use { it.readText() }) }
            ?: note
    }
    val header = "${c.displayName()}\n${c.by}"
    // Not clickable, so not on a plank: straight on the background like the other help texts.
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            header,
            style = wood?.style(MaterialTheme.typography.titleMedium)
                ?: MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.woodTextRelief(wood),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            body.trim(),
            style = MaterialTheme.typography.bodyLarge.copy(
                color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant),
            modifier = Modifier.woodTextRelief(wood),
        )
    }
}

/**
 * License files are hard-wrapped for an 80-column terminal, which breaks badly on a phone. This
 * joins the lines of each paragraph (paragraphs are separated by blank lines) so the text wraps to
 * the screen instead; the words are unchanged.
 */
internal fun reflow(text: String): String =
    text.replace("\r\n", "\n").split(Regex("\n\\s*\n"))
        .map { para -> para.lines().joinToString(" ") { it.trim() }.trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n\n")
