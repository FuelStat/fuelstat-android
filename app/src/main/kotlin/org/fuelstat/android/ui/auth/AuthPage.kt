package org.fuelstat.android.ui.auth

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import org.fuelstat.android.R
import org.fuelstat.android.design.Spacing

/** Page of the signed-out flow: large title and a narrow scrolling column that stays above the keyboard. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuthPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    icon: Int? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        modifier = modifier.imePadding(),
        topBar = {
            if (onBack != null || onClose != null) {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = onBack ?: onClose ?: {}) {
                            if (onBack != null) {
                                Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.design_back))
                            } else {
                                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.design_close))
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.m)
                    .padding(top = if (onBack == null && onClose == null) Spacing.xl else Spacing.xs, bottom = Spacing.l),
                verticalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                if (icon != null) Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        Modifier.padding(bottom = Spacing.xs),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                content()
            }
        }
    }
}

internal const val RELEASES_URL = "https://github.com/FuelStat/fuelstat-android/releases"
internal const val TERMS_PAGE = "pages/nutzungsbedingungen.php"
internal const val PRIVACY_PAGE = "pages/datenschutz.php"

/** Opens a page in a Custom Tab, or in any browser when there is none that supports it. */
internal fun Context.openWebPage(url: String) {
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, url.toUri())
    } catch (_: ActivityNotFoundException) {
        // No browser at all: nothing the app could offer instead.
    }
}

/** Opens an address outside the app, so that a downloaded update survives leaving the page. */
internal fun Context.openInBrowser(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        // See openWebPage
    }
}
