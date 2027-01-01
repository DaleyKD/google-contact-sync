package com.delyk.contactcopy.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.delyk.contactcopy.BuildConfig

fun versionLine(name: String, code: Int, built: String): String = "Version $name ($code) \u00b7 built $built"

@Composable
internal fun About() {
    Text(
        "About",
        Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        ListItem(
            headlineContent = { Text("Google Contact Ferry") },
            supportingContent = { Text(versionLine(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.BUILD_DATE)) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
    Text(
        "Copies contacts one way. The From account is never changed.\n\n" +
            "No internet permission: Google's own sync does the uploading.\n\n" +
            "Made by Kyle Daley \u00b7 @daleykd on GitHub",
        Modifier.padding(16.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
