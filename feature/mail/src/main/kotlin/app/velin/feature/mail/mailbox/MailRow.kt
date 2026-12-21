package app.velin.feature.mail.mailbox

import java.time.format.DateTimeFormatter
import app.kit.ui.rememberTimeFormatter
import app.kit.ui.formatListDate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.graphics.shapes.Morph
import app.velin.core.designsystem.component.SenderAvatar
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.feature.mail.R
import app.velin.feature.mail.model.LabelUi
import app.velin.feature.mail.model.MailSummaryUi
import app.velin.feature.mail.model.ReplyState

/** Accessibility actions that mirror the swipe gestures, so they never depend on gestures alone. */
data class MailRowActions(
    val onArchive: () -> Unit,
    val onTrash: () -> Unit,
    val onToggleRead: () -> Unit,
    /** In Trash and Spam, [onTrash] deletes permanently after a confirmation. */
    val trashDeletes: Boolean = false,
)

@Composable
fun MailRow(
    mail: MailSummaryUi,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    /** Null in lists without selection, such as search results. */
    onLongClick: (() -> Unit)?,
    actions: MailRowActions?,
    modifier: Modifier = Modifier,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(0, 1),
    enabled: Boolean = true,
    timeFormatter: DateTimeFormatter = rememberTimeFormatter(),
) {
    val colors = MaterialTheme.colorScheme
    val date = formatListDate(mail.receivedAt, timeFormatter)
    val description = mailDescription(mail, date)
    val archiveLabel = stringResource(R.string.action_archive)
    val trashLabel = stringResource(if (actions?.trashDeletes == true) R.string.action_delete_forever else R.string.action_trash)
    val readLabel = stringResource(if (mail.unread) R.string.action_mark_read else R.string.action_mark_unread)

    val selectLabel = stringResource(if (selected && selectionMode) R.string.mailbox_deselect_mail else R.string.mailbox_select_mail)
    SegmentedListItem(
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = if (onLongClick != null) selectLabel else null,
        shapes = shapes,
        colors = ListItemDefaults.segmentedColors(
            containerColor = if (mail.unread) colors.surfaceContainerHigh else colors.surfaceContainerLow,
            selectedContainerColor = colors.secondaryContainer,
        ),
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = description
                if (enabled && actions != null) customActions = listOf(
                    CustomAccessibilityAction(archiveLabel) { actions.onArchive(); true },
                    CustomAccessibilityAction(trashLabel) { actions.onTrash(); true },
                    CustomAccessibilityAction(readLabel) { actions.onToggleRead(); true },
                )
            },
        leadingContent = {
            Box(
                Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .then(if (onLongClick == null) Modifier else Modifier
                        .clickable(enabled = enabled, onClickLabel = selectLabel, role = Role.Button, onClick = onLongClick)
                        .semantics { contentDescription = selectLabel }),
                contentAlignment = Alignment.Center,
            ) {
                SelectableAvatar(mail = mail, selected = selected, selectionMode = selectionMode)
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = mail.heading.ifBlank { mail.headingAddress },
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (mail.unread) FontWeight.Bold else FontWeight.Medium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (mail.conversationSize > 1) {
                        Text(
                            text = mail.conversationSize.toString(),
                            modifier = Modifier.padding(start = 6.dp)
                                .clip(CircleShape)
                                .background(colors.secondaryContainer)
                                .padding(horizontal = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSecondaryContainer,
                            maxLines = 1,
                        )
                    }
                }
                StatusIcons(mail)
                Text(
                    text = date,
                    modifier = Modifier.padding(start = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (mail.unread) FontWeight.Bold else FontWeight.Normal,
                    color = if (mail.unread) colors.primary else colors.onSurfaceVariant,
                )
            }
            Text(
                text = mail.subject.ifBlank { stringResource(R.string.mail_no_subject) },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (mail.unread) FontWeight.SemiBold else FontWeight.Normal,
                color = if (mail.unread) colors.onSurface else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (mail.labels.isNotEmpty()) {
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    mail.labels.forEach { LabelChip(it, Modifier.weight(1f, fill = false), dot = true) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectableAvatar(mail: MailSummaryUi, selected: Boolean, selectionMode: Boolean) {
    val checked = selected && selectionMode
    val motion = MaterialTheme.motionScheme
    val scale by animateFloatAsState(
        if (selectionMode && !selected) 0.9f else 1f, motion.fastSpatialSpec(), label = "avatarScale",
    )
    val progress by animateFloatAsState(
        if (checked) 1f else 0f, motion.fastSpatialSpec(), label = "avatarShape",
    )
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val shape = remember(morph, progress) {
        object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
                val path = morph.toPath(progress = progress.coerceIn(0f, 1f), path = Path())
                path.transform(Matrix().apply { scale(size.width, size.height) })
                return Outline.Generic(path)
            }
        }
    }
    AnimatedContent(
        targetState = checked,
        modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
        transitionSpec = { fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
        label = "avatarSelection",
    ) { isSelected ->
        if (isSelected) {
            Box(
                Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primary, shape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(VelinIcons.Check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                )
            }
        } else {
            SenderAvatar(name = mail.heading, address = mail.headingAddress, shape = shape)
        }
    }
}

@Composable
private fun StatusIcons(mail: MailSummaryUi) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    val iconModifier = Modifier
        .padding(start = 6.dp)
        .size(16.dp)
    val replyIcon = when (mail.replyState) {
        ReplyState.None -> null
        ReplyState.Replied -> VelinIcons.Reply
        ReplyState.Forwarded, ReplyState.RepliedAndForwarded -> VelinIcons.Forward
    }
    if (replyIcon != null) Icon(painterResource(replyIcon), null, iconModifier, tint)
    if (mail.confidential) Icon(painterResource(VelinIcons.Lock), null, iconModifier, tint)
    if (mail.hasAttachments) Icon(painterResource(VelinIcons.AttachFile), null, iconModifier, tint)
}

/** With [dot], the chip is tonal and the label color shows as a dot before the name. */
@Composable
internal fun LabelChip(label: LabelUi, modifier: Modifier = Modifier, dot: Boolean = false) {
    if (!dot) {
        val (container, content) = labelColors(label.colorHex)
        Text(
            text = label.name,
            modifier = modifier
                .clip(MaterialTheme.shapes.extraSmall)
                .background(container)
                .padding(horizontal = 6.dp, vertical = 1.dp),
            style = MaterialTheme.typography.labelSmall,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        return
    }
    Row(
        modifier = modifier
            .height(24.dp)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(labelColors(label.colorHex).first, CircleShape))
        Text(
            text = label.name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * User-chosen label colors are arbitrary, so the text color is picked for contrast instead of
 * taken from the theme. Invalid or missing colors fall back to the tertiary container pair.
 */
@Composable
private fun labelColors(colorHex: String?): Pair<Color, Color> {
    val parsed = colorHex?.let(::parseHexColor)
        ?: return MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    return parsed to contentColorFor(parsed)
}

internal fun parseHexColor(hex: String): Color? {
    val digits = hex.removePrefix("#")
    if (digits.length != 6 || !digits.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return Color(0xFF000000 or digits.toLong(16))
}

// WCAG relative luminance threshold where black and white text have equal contrast.
internal fun contentColorFor(background: Color): Color {
    fun channel(c: Float) = if (c <= 0.03928f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    val luminance = 0.2126f * channel(background.red) + 0.7152f * channel(background.green) + 0.0722f * channel(background.blue)
    return if (luminance > 0.179f) Color.Black else Color.White
}

@Composable
private fun mailDescription(mail: MailSummaryUi, date: String): String {
    val parts = buildList {
        if (mail.unread) add(stringResource(R.string.mail_unread))
        add(mail.heading.ifBlank { mail.headingAddress })
        add(mail.subject.ifBlank { stringResource(R.string.mail_no_subject) })
        add(date)
        if (mail.conversationSize > 1) add(pluralStringResource(R.plurals.mail_conversation_size, mail.conversationSize, mail.conversationSize))
        when (mail.replyState) {
            ReplyState.None -> Unit
            ReplyState.Replied -> add(stringResource(R.string.mail_replied))
            ReplyState.Forwarded -> add(stringResource(R.string.mail_forwarded))
            ReplyState.RepliedAndForwarded -> add(stringResource(R.string.mail_replied_forwarded))
        }
        if (mail.confidential) add(stringResource(R.string.mail_confidential))
        if (mail.hasAttachments) add(stringResource(R.string.mail_has_attachments))
        mail.labels.forEach { add(it.name) }
    }
    return parts.joinToString(", ")
}
