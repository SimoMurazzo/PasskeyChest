package app.passkeychest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.annotation.RawRes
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
import androidx.compose.ui.unit.dp
import app.passkeychest.R

/** A license whose full text ships in res/raw, or, for data with no license text, only a note. */
internal enum class License(val label: String, @RawRes val text: Int?, val note: String? = null) {
    APACHE_2_0("Apache License 2.0", R.raw.license_apache_2_0),
    BOUNCY_CASTLE("Bouncy Castle Licence (MIT)", R.raw.license_bouncycastle),
    CHECKER_FRAMEWORK_MIT("MIT License", R.raw.license_checker_framework),
    UNLICENSE("The Unlicense", R.raw.license_unlicense),
    CC0_1_0("CC0 1.0 Universal", R.raw.license_cc0_1_0),
    CC_BY_3_0_US("CC BY 3.0 US", null,
        "The EFF large wordlist by the Electronic Frontier Foundation (https://www.eff.org/dice) is licensed " +
            "under the Creative Commons Attribution 3.0 United States license " +
            "(https://creativecommons.org/licenses/by/3.0/us/). PasskeyChest bundles it unchanged."),
    PUBLISHED_BY_GOOGLE("Public data", null,
        "A snapshot of Google's public list of browsers allowed to vouch for a website's origin " +
            "(https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json), bundled unchanged."),
}

/**
 * Everything third-party that ships in the APK. Keep in step with the runtime dependencies
 * (`./gradlew :app:dependencies --configuration releaseRuntimeClasspath`) when adding one.
 * AndroidX is listed once, for all its libraries.
 */
internal class Credit(val name: String, val by: String, val usedFor: String, val license: License)

internal val LIBRARY_CREDITS = listOf(
    Credit("AndroidX (Jetpack)", "Google", "Compose UI, Credential Manager, CameraX, activities and lifecycles", License.APACHE_2_0),
    Credit("Kotlin standard library, kotlinx.coroutines, kotlinx.serialization, atomicfu", "JetBrains", "The language runtime and background work", License.APACHE_2_0),
    Credit("JetBrains Java Annotations", "JetBrains", "Nullability annotations", License.APACHE_2_0),
    Credit("Guava", "Google", "The public suffix list for checking which site may use a passkey; utilities AndroidX and CameraX depend on", License.APACHE_2_0),
    Credit("Dagger", "The Dagger authors", "Dependency injection inside CameraX", License.APACHE_2_0),
    Credit("javax.inject and jakarta.inject", "The JSR-330 authors, Eclipse Foundation", "Annotations Dagger depends on", License.APACHE_2_0),
    Credit("Error Prone, J2ObjC, AutoValue and JSR-305 annotations", "Google and the FindBugs authors", "Annotations CameraX's libraries depend on", License.APACHE_2_0),
    Credit("Checker Framework qualifiers", "The Checker Framework developers", "Annotations Guava depends on", License.CHECKER_FRAMEWORK_MIT),
    Credit("JSpecify", "The JSpecify authors", "Nullability annotations", License.APACHE_2_0),
    Credit("ZXing", "The ZXing authors", "Reading the QR code for using passkeys on a computer", License.APACHE_2_0),
    Credit("Bouncy Castle", "The Legion of the Bouncy Castle", "ML-DSA, Ed25519 and Argon2id", License.BOUNCY_CASTLE),
    Credit("CBOR (Java)", "Peter O.", "Passkey keys and attestation objects in CBOR", License.UNLICENSE),
    Credit("Numbers and DataUtilities", "Peter O.", "Helpers the CBOR library depends on", License.CC0_1_0),
)

internal val DATA_CREDITS = listOf(
    Credit("EFF large wordlist", "Electronic Frontier Foundation", "Backup passphrases", License.CC_BY_3_0_US),
    Credit("Privileged browsers list", "Google", "Which browsers may vouch for a website", License.PUBLISHED_BY_GOOGLE),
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
                    title = { WoodTitle(selected?.license?.label ?: "Credits", wood) },
                    navigationIcon = {
                        IconButton(onClick = { if (selected != null) open = null else onBack() }) {
                            TopBarIcon(R.drawable.ic_arrow_back, "Back", wood)
                        }
                    },
                )
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize().verticalScroll(if (selected == null) listScroll else rememberScrollState())) {
                if (selected != null) LicenseText(selected, wood)
                else {
                    Text(
                        "PasskeyChest depends on these open source projects, from the cryptography that protects " +
                            "your passkeys, to the format those are exchanged. Consider sponsoring their work to support " +
                            "future development. Tap one to read its license.",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            color = wood?.textSecondary ?: MaterialTheme.colorScheme.onSurfaceVariant),
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).woodTextRelief(wood),
                    )
                    Section("Libraries", wood, seed = 17.4f) {
                        LIBRARY_CREDITS.forEach { CreditRow(it, wood) { open = it.name } }
                    }
                    Section("Bundled data", wood, seed = 52.8f) {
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
                    Text("${c.by} · ${c.license.label}", style = summaryStyle, modifier = Modifier.woodTextRelief(onPlank))
                    Text(c.usedFor, style = summaryStyle, modifier = Modifier.woodTextRelief(onPlank))
                }
            },
        ) { Text(c.name, style = titleStyle, modifier = Modifier.woodTextRelief(onPlank)) }
    }
    if (wood == null) Surface(shape = RoundedCornerShape(4.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) { row() }
    else row()
}

@Composable
private fun LicenseText(c: Credit, wood: WoodPalette?) {
    val resources = LocalResources.current
    val body = remember(c.license) {
        c.license.text?.let { id -> reflow(resources.openRawResource(id).bufferedReader().use { it.readText() }) }
            ?: c.license.note.orEmpty()
    }
    val header = "${c.name}\n${c.by}"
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
