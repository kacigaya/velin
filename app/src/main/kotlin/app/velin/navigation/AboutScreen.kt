package app.velin.navigation

import androidx.annotation.RawRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.kit.ui.AboutDeveloperRow
import app.kit.ui.AboutLinkRow
import app.kit.ui.AboutWhatsNewButton
import app.kit.ui.LicenseEntry
import app.kit.ui.LicenseGroup
import app.kit.ui.LicenseTextScreen
import app.kit.ui.LicensesScreen
import app.kit.ui.ProjectLinks
import app.kit.ui.SettingsGroup
import app.velin.BuildConfig
import app.velin.R
import app.velin.core.designsystem.icon.VelinIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.kit.ui.AboutScreen as KitAboutScreen

private const val DEVELOPER_URL = "https://github.com/kacigaya"
private val Links = ProjectLinks("https://github.com/kacigaya/velin", BuildConfig.VERSION_NAME)

@Composable
internal fun AboutScreen(
    onBack: () -> Unit,
    onOpenLink: (String) -> Unit,
    onAppLicense: () -> Unit,
    onLicenses: () -> Unit,
) {
    val openIcon = painterResource(VelinIcons.OpenInNew)
    val chevron = painterResource(R.drawable.ic_chevron_right)
    val licenseKinds = LicenseGroups.filter { it.second.isNotEmpty() }.joinToString(", ") { it.first.shortName }
    KitAboutScreen(
        title = stringResource(R.string.about_title),
        appName = stringResource(R.string.app_name),
        version = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
        backIcon = painterResource(VelinIcons.ArrowBack),
        backLabel = stringResource(R.string.about_back),
        onBack = onBack,
        action = {
            AboutWhatsNewButton(stringResource(R.string.about_whats_new), openIcon, onClick = { onOpenLink(Links.release) })
        },
    ) {
        item(key = "developer") {
            SettingsGroup(title = stringResource(R.string.about_developer)) {
                AboutDeveloperRow(
                    name = stringResource(R.string.about_developer_name),
                    summary = stringResource(R.string.about_developer_summary),
                    avatar = painterResource(R.drawable.developer_avatar),
                    openIcon = openIcon,
                    onClick = { onOpenLink(DEVELOPER_URL) },
                )
            }
        }
        item(key = "help") {
            SettingsGroup(title = stringResource(R.string.about_help)) {
                AboutLinkRow(
                    title = stringResource(R.string.about_issues),
                    summary = stringResource(R.string.about_issues_link),
                    openIcon = openIcon,
                    icon = painterResource(R.drawable.ic_issue),
                    index = 0,
                    count = 2,
                    onClick = { onOpenLink(Links.issues) },
                )
                AboutLinkRow(
                    title = stringResource(R.string.about_privacy),
                    summary = stringResource(R.string.about_privacy_summary),
                    openIcon = openIcon,
                    icon = painterResource(R.drawable.ic_privacy),
                    index = 1,
                    count = 2,
                    onClick = { onOpenLink(Links.privacy) },
                )
            }
        }
        item(key = "credits") {
            SettingsGroup(title = stringResource(R.string.about_credits)) {
                AboutLinkRow(
                    title = stringResource(R.string.about_source),
                    summary = stringResource(R.string.about_source_link),
                    openIcon = openIcon,
                    icon = painterResource(R.drawable.ic_code),
                    index = 0,
                    count = 3,
                    onClick = { onOpenLink(Links.source) },
                )
                AboutLinkRow(
                    title = stringResource(R.string.about_app_license),
                    summary = stringResource(R.string.about_app_license_summary),
                    openIcon = chevron,
                    icon = painterResource(R.drawable.ic_license),
                    index = 1,
                    count = 3,
                    onClick = onAppLicense,
                )
                AboutLinkRow(
                    title = stringResource(R.string.about_licenses),
                    summary = pluralStringResource(R.plurals.about_licenses_summary, Components.size, Components.size, licenseKinds),
                    openIcon = chevron,
                    icon = painterResource(R.drawable.ic_document),
                    index = 2,
                    count = 3,
                    onClick = onLicenses,
                )
            }
        }
    }
}

@Composable
internal fun OpenSourceLicensesScreen(onBack: () -> Unit, onOpen: (Component) -> Unit) {
    val groups = LicenseGroups.filter { it.second.isNotEmpty() }.map { (license, components) ->
        LicenseGroup(license.title, components.map { LicenseEntry(it.name, summary(it)) })
    }
    LicensesScreen(
        title = stringResource(R.string.licenses_title),
        subtitle = pluralStringResource(R.plurals.licenses_subtitle, Components.size, Components.size),
        groups = groups,
        onOpen = { group, entry ->
            Components.firstOrNull { it.license.title == group.license && it.name == entry.name }?.let(onOpen)
        },
        openIcon = painterResource(R.drawable.ic_chevron_right),
        backIcon = painterResource(VelinIcons.ArrowBack),
        backLabel = stringResource(R.string.licenses_back),
        onBack = onBack,
    )
}

@Composable
internal fun ComponentLicenseScreen(component: Component, onBack: () -> Unit) {
    val includes = if (component.parts.isEmpty()) emptyList()
    else listOf(stringResource(R.string.license_includes, component.parts.joinToString(", ")))
    LicenseTextScreen(
        title = component.name,
        subtitle = component.license.title,
        paragraphs = includes + rawParagraphs(component.license.text),
        backIcon = painterResource(VelinIcons.ArrowBack),
        backLabel = stringResource(R.string.license_text_back),
        onBack = onBack,
    )
}

@Composable
internal fun AppLicenseScreen(onBack: () -> Unit) {
    LicenseTextScreen(
        title = stringResource(R.string.about_app_license),
        subtitle = License.Gpl3.title,
        paragraphs = rawParagraphs(AppLicenseText),
        backIcon = painterResource(VelinIcons.ArrowBack),
        backLabel = stringResource(R.string.license_text_back),
        onBack = onBack,
    )
}

@Composable
private fun summary(component: Component): String =
    component.version ?: pluralStringResource(R.plurals.license_parts, component.parts.size, component.parts.size)

@Composable
private fun rawParagraphs(@RawRes id: Int): List<String> {
    val resources = LocalResources.current
    val paragraphs by produceState(emptyList<String>(), id) {
        value = withContext(Dispatchers.IO) {
            licenseParagraphs(resources.openRawResource(id).bufferedReader().use { it.readText() })
        }
    }
    return paragraphs
}
