package com.delyk.contactcopy.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.delyk.contactcopy.contacts.ContactsReader
import com.delyk.contactcopy.core.Kind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val Section.tag: String
    get() = when (this) {
        Section.DECIDE -> "Decide"
        Section.DELETE -> "Delete copy?"
        Section.RECREATE -> "Copy again?"
        Section.UPDATE -> "Update"
        Section.MATCH -> "Match"
        Section.ADD -> "New"
    }

internal val Section.tile: String
    get() = when (this) {
        Section.DECIDE -> "Need a decision"
        Section.DELETE -> "Deletions to review"
        Section.RECREATE -> "Deleted in Gmail"
        Section.UPDATE -> "To update"
        Section.MATCH -> "Matched"
        Section.ADD -> "New contacts"
    }

@Composable
internal fun tagColor(section: Section): Color = when (section) {
    Section.DELETE -> MaterialTheme.colorScheme.error
    Section.DECIDE, Section.RECREATE -> MaterialTheme.colorScheme.tertiary
    Section.UPDATE, Section.MATCH -> MaterialTheme.colorScheme.secondary
    Section.ADD -> MaterialTheme.colorScheme.primary
}

@Composable
internal fun ContactCard(model: CopyViewModel, row: com.delyk.contactcopy.ui.Row) {
    val choices = model.state.choices
    val enabled = !model.state.busy
    var open by rememberSaveable { mutableStateOf(false) }

    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Avatar(row.name, row.originalPhoto ?: row.copyPhoto)
            Column(Modifier.weight(1f)) {
                Text(
                    row.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val line = summary(row)
                if (!open && line.isNotEmpty()) {
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(row.section.tag, style = MaterialTheme.typography.labelMedium, color = tagColor(row.section))
            }
            row.ticked?.let { ticked ->
                Checkbox(checked = ticked, onCheckedChange = { model.change(choices.toggle(row)) }, enabled = enabled)
            }
        }
        val explanation = explain(
            row.section,
            model.state.source?.name.orEmpty(),
            model.state.target?.name.orEmpty(),
        )
        // Deleting and copying again are never ticked for the user, so they are explained without being opened.
        val asksFirst = row.section == Section.DELETE || row.section == Section.RECREATE
        if (asksFirst && !open) {
            Text(
                explanation,
                Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (open) {
            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(explanation, style = MaterialTheme.typography.bodySmall)
                row.details.forEach { DetailLine(it) }
                row.existing?.let { existing ->
                    HorizontalDivider()
                    Text(
                        "In Gmail now: ${existing.name}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    existing.details.forEach { DetailLine(it) }
                }
            }
        }
        if (row.needsAnswer) {
            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                row.conflicts.forEach { conflict ->
                    Text(question(conflict), style = MaterialTheme.typography.bodySmall)
                    if (conflict.source.kind == Kind.PHOTO) {
                        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            listOf("Original" to row.originalPhoto, "Gmail" to row.copyPhoto).forEach { (side, id) ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Avatar(row.name, id, 96.dp)
                                    Text(side, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    Option("Use the original", conflict in choices.useSource[row.id].orEmpty(), enabled) {
                        model.change(choices.settle(row.id, conflict, keepMine = false))
                    }
                    Option("Keep what Gmail has", conflict in choices.keepMine[row.id].orEmpty(), enabled) {
                        model.change(choices.settle(row.id, conflict, keepMine = true))
                    }
                }
                if (row.section == Section.DECIDE) {
                    val decided = row.id in choices.decisions
                    val chosen = choices.decisions[row.id]
                    row.candidates.forEach { candidate ->
                        Option(
                            "Same as ${candidate.name}",
                            chosen == candidate.id,
                            enabled,
                            candidate.details.joinToString("\n") { it.value },
                        ) {
                            model.change(choices.decide(row.id, candidate.id))
                        }
                    }
                    Option("Copy as a new contact", decided && chosen == null, enabled) {
                        model.change(choices.decide(row.id, null))
                    }
                    Option("Decide later", !decided, enabled) { model.change(choices.undecide(row.id)) }
                }
            }
        }
    }
}

@Composable
private fun DetailLine(detail: Detail) {
    Column {
        if (detail.caption.isNotEmpty()) {
            Text(
                detail.caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(detail.value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Option(text: String, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) =
    Option(text, selected, enabled, "", onSelect)

@Composable
private fun Option(text: String, selected: Boolean, enabled: Boolean, under: String, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (under.isNotEmpty()) {
                Text(under, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val AVATAR_COLORS = listOf(
    Color(0xFF00696E), Color(0xFF3F5AA9), Color(0xFF8E4585), Color(0xFFA0522D),
    Color(0xFF4F6F35), Color(0xFFB03A48), Color(0xFF6A4FB3), Color(0xFF8A6A00),
)

/** The contact's picture, or a colored circle with the initial. The same name always gets the same color. */
@Composable
internal fun Avatar(name: String, photoOf: Long? = null, size: Dp = 44.dp) {
    val resolver = LocalContext.current.contentResolver
    // Loaded as the card comes into view, off the main thread.
    val picture by produceState<ImageBitmap?>(null, photoOf) {
        value = photoOf?.let { id ->
            withContext(Dispatchers.IO) {
                ContactsReader(resolver).photo(id)
                    ?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
            }
        }
    }
    val shown = picture
    if (shown != null) {
        Image(shown, contentDescription = null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
        return
    }
    Box(
        Modifier.size(size).background(AVATAR_COLORS[name.hashCode().mod(AVATAR_COLORS.size)], CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
internal fun BigButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp)) {
        Text(text)
    }
}

@Composable
internal fun Banner(text: String, error: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (error) colors.errorContainer else colors.secondaryContainer,
            contentColor = if (error) colors.onErrorContainer else colors.onSecondaryContainer,
        ),
    ) {
        Text(text, Modifier.padding(16.dp))
    }
}

@Composable
internal fun Hint(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
