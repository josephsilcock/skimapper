package skimapper.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import skimapper.core.ElementId
import skimapper.core.LocationState
import skimapper.core.SettingsPage
import skimapper.core.Wording

/** The side of the square, in dp, that the button and its gap take up in the corner of the map. */
const val LOCATION_BUTTON_CORNER = 60.0

@Composable
fun LocationButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick,
        modifier.size(48.dp).testTag(ElementId.MY_LOCATION).semantics {
            contentDescription = Wording.SHOW_LOCATION
            role = Role.Button
        },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
    ) {
        Icon(painterResource(R.drawable.my_location), contentDescription = null, Modifier.padding(12.dp))
    }
}

/** The "Your location" section of the list. */
@Composable
fun LocationSection(location: LocationState) {
    val context = LocalContext.current
    Column {
        Heading(Wording.LOCATION_HEADING)
        for (row in location.rows) ListRowView(row)
        location.settings?.let { page ->
            TextButton(
                { context.startActivity(page.intent(context)) },
                Modifier.padding(start = 4.dp).testTag(ElementId.OPEN_SETTINGS),
            ) { Text(Wording.OPEN_SETTINGS) }
        }
    }
}

/** Says the result of a tap to someone using a screen reader. */
@Composable
fun LocationAnnouncement(location: LocationState, onLocation: ((LocationState) -> LocationState) -> Unit) {
    val view = LocalView.current
    LaunchedEffect(location.announcement) {
        location.announcement?.let {
            // The replacement, a live region, would also announce every change as the user moves, and would stay
            // silent when a tap gives the same result as before.
            @Suppress("DEPRECATION")
            view.announceForAccessibility(it)
            onLocation(LocationState::announced)
        }
    }
}

private fun SettingsPage.intent(context: Context): Intent = when (this) {
    SettingsPage.APP ->
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    SettingsPage.LOCATION -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
}
