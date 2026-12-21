package app.versoreader.shared.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.core.ProgressScope
import app.versoreader.shared.core.ReaderChrome
import app.versoreader.shared.core.Theme
import app.versoreader.shared.design.paperPreviewColors
import app.versoreader.shared.i18n.LocalStrings

/** The open book's page and furniture for the Page layout preview, when opened from the reader. */
data class PageLayoutPreviewData(
    val bitmap: ImageBitmap?,
    val chrome: ReaderChrome?,
    val paper: Theme,
    val title: String,
    val authors: String,
    val rtl: Boolean = false,
)

/**
 * The single live Page layout preview. It shows the open book's current page
 * and real values when [preview] is present, or a paper-coloured placeholder
 * with line bars and the selected fields' names otherwise.
 */
@Composable
internal fun PageLayoutPreview(
    settings: PhoneSettings,
    preview: PageLayoutPreviewData?,
    appDark: Boolean,
    clockText: String,
    batteryPercent: Int?,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val paper = preview?.paper ?: settings.readingTheme(appDark)
    val colors = paperPreviewColors(paper)
    val background = colors.background
    val ink = colors.text
    val chrome = preview?.chrome
    val fieldText = { field: ReaderBarField ->
        if (field == ReaderBarField.Nothing) {
            ""
        } else {
            readerBarText(
                field = field,
                chrome = chrome,
                strings = strings,
                clockText = clockText,
                batteryPercent = batteryPercent,
                placeholder = chrome == null,
            )
        }
    }
    val rtl = preview?.rtl ?: false
    val marginShare = settings.marginPreset.mm / 100f
    BoxWithConstraints(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
        val marginPad = maxWidth * marginShare
        val headerPad = maxWidth * 0.06f
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 136.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(background)
                .border(1.dp, ink.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                .padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val header = settings.headerField
            val headerText = fieldText(header)
            if (headerText.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = headerPad)
                        .heightIn(min = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = headerText,
                        color = ink,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = marginPad)
                    .height(66.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (preview?.bitmap != null) {
                    Image(
                        bitmap = preview.bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)),
                    )
                } else {
                    PlaceholderLines(ink.copy(alpha = 0.16f))
                }
            }
            val leftText = fieldText(settings.footerLeftField)
            val rightText = fieldText(settings.footerRightField)
            if (leftText.isNotEmpty() || rightText.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = marginPad)
                        .heightIn(min = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = leftText,
                        color = ink,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = rightText,
                        color = ink,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            val style = settings.progressBarStyle
            if (style != ProgressBarStyle.Off) {
                val book = settings.progressScope == ProgressScope.Book
                val fraction = if (chrome != null) {
                    (if (book) chrome.bookProgress else chrome.chapterProgress) / 10_000f
                } else {
                    (if (book) PREVIEW_BOOK_PROGRESS else PREVIEW_CHAPTER_PROGRESS) / 10_000f
                }.coerceIn(0f, 1f)
                val ticks = if (chrome != null) chrome.ticks else PREVIEW_TICKS
                val showTicks = book && style == ProgressBarStyle.Chapters
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = marginPad)
                        .height(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ProgressTrack(
                        fraction = fraction,
                        ticks = if (showTicks) ticks else emptyList(),
                        trackColor = ink.copy(alpha = 0.18f),
                        fillColor = ink.copy(alpha = 0.78f),
                        rtl = rtl,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaceholderLines(color: Color) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        listOf(1f, 0.86f, 0.72f).forEach { share ->
            Box(
                Modifier
                    .fillMaxWidth(share)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color),
            )
        }
    }
}

@Composable
internal fun ProgressTrack(
    fraction: Float,
    ticks: List<Int>,
    trackColor: Color,
    fillColor: Color,
    rtl: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.fillMaxWidth().height(6.dp)) {
        val thickness = 2.dp.toPx()
        val top = (size.height - thickness) / 2f
        val lineSize = Size(size.width, thickness)
        val radius = thickness / 2f
        val corners = CornerRadius(radius, radius)
        drawRoundRect(color = trackColor, topLeft = Offset(0f, top), size = lineSize, cornerRadius = corners)
        val width = size.width * fraction.coerceIn(0f, 1f)
        if (width > 0f) {
            val left = if (rtl) size.width - width else 0f
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(left, top),
                size = Size(width, thickness),
                cornerRadius = corners,
            )
        }
        for (tick in ticks) {
            val share = (tick / 10_000f).coerceIn(0f, 1f)
            val x = if (rtl) size.width * (1f - share) else size.width * share
            drawLine(
                color = fillColor.copy(alpha = 0.85f),
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1.5.dp.toPx(),
            )
        }
    }
}