package app.versoreader.shared.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.versoreader.shared.core.BookFont
import app.versoreader.shared.core.HighlightStyle
import app.versoreader.shared.core.ParagraphsMode
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.core.ProgressScope
import app.versoreader.shared.core.ReaderChrome
import app.versoreader.shared.core.TextAlignment
import app.versoreader.shared.core.Theme
import app.versoreader.shared.core.TypographySettings
import app.versoreader.shared.design.dimAlpha
import app.versoreader.shared.design.highlightFill
import app.versoreader.shared.design.highlightLine
import app.versoreader.shared.design.paperPreviewColors
import app.versoreader.shared.design.rememberBookFontFamily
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
 * The open book's page for the Text page's pinned preview; null when no book
 * with real text is open, and the preview then draws the sample text instead.
 */
data class TextPreviewData(val bitmap: ImageBitmap?)

/**
 * The paper card both pinned previews share: rounded corners, the paper's
 * colour and a hairline border.
 */
@Composable
private fun PreviewCard(
    background: Color,
    border: Color,
    minHeight: androidx.compose.ui.unit.Dp,
    /** The reading brightness's black layer over the card. */
    dim: Float = 0f,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(RoundedCornerShape(18.dp))
            .drawWithContent {
                drawContent()
                if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
            }
            .background(background)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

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
    val marginShare = settings.pageLayout.marginsSides / 100f
    BoxWithConstraints(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
        val marginPad = maxWidth * marginShare
        val headerPad = maxWidth * 0.06f
        val wide = maxWidth >= 560.dp
        PreviewCard(background, ink.copy(alpha = 0.16f), 136.dp) {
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
                    PlaceholderLines(
                        color = ink.copy(alpha = 0.16f),
                        twoColumns = settings.pageLayout.twoPages && wide,
                    )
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

/**
 * The Text page's pinned preview. With a real book open it shows that book's
 * page (or, while a control is dragged, the passage laid out with the unsaved
 * settings). Without one, it draws the sample text with the chosen settings.
 * The preview is dimmed by the reading brightness, as the reader page is.
 */
@Composable
internal fun TextPreview(
    settings: PhoneSettings,
    draft: TextDraft?,
    preview: TextPreviewData?,
    fonts: List<BookFont>,
    appDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val typography = draft?.typography ?: settings.typography
    val brightness = draft?.brightness ?: settings.brightness
    val colors = paperPreviewColors(settings.readingTheme(appDark))
    val height = (LocalWindowInfo.current.containerDpSize.height * 0.28f).coerceIn(110.dp, 240.dp)
    Box(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
        PreviewCard(colors.background, colors.text.copy(alpha = 0.16f), 0.dp, dimAlpha(brightness)) {
            Box(Modifier.fillMaxWidth().height(height).clipToBounds()) {
                if (preview != null) {
                    if (preview.bitmap != null) {
                        Image(
                            bitmap = preview.bitmap,
                            contentDescription = null,
                            // The top of the page at nearly its real size: a
                            // whole page would be too small to judge.
                            contentScale = ContentScale.FillWidth,
                            alignment = Alignment.TopCenter,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        PlaceholderLines(colors.text.copy(alpha = 0.16f))
                    }
                } else {
                    TextSample(
                        typography = typography,
                        ink = colors.text,
                        fonts = fonts,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * The sample the Text page shows with no book, or with a PDF or comic: a
 * heading, a paragraph and a quotation drawn with the chosen settings. It
 * needn't match the engine exactly; word spacing and hyphenation have no
 * Compose equivalent and stay out.
 */
@Composable
private fun TextSample(
    typography: TypographySettings,
    ink: Color,
    fonts: List<BookFont>,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val family = rememberBookFontFamily(fonts.firstOrNull { it.name == effectiveTypeface(typography.font, false) })
    // The engine's points are physical: 72 to an inch of 160 dp, whatever the system's font size.
    val sizeDp = (typography.sizePt * 160f / 72f).dp
    val size = with(LocalDensity.current) { sizeDp.toSp() }
    val lineHeight = size * (typography.lineSpacing / 100f)
    val weight = FontWeight(typography.weight.coerceIn(1, 1000))
    val align = when (typography.alignment) {
        TextAlignment.Book, TextAlignment.Justify -> TextAlign.Justify
        TextAlignment.Left -> TextAlign.Start
    }
    val spaced = typography.paragraphs == ParagraphsMode.Spaced
    val indent = when {
        typography.paragraphs == ParagraphsMode.Indented -> 1.2f
        spaced && typography.spacedIndent -> 1.2f
        else -> 0f
    }
    val gap = if (spaced) sizeDp * (typography.paragraphSpacing / 100f) else 0.dp
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        Text(
            text = strings.t("settings-preview-heading"),
            color = ink,
            fontFamily = family,
            fontSize = size * 1.2f,
            lineHeight = lineHeight * 1.2f,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = strings.t("settings-preview-paragraph"),
            color = ink,
            fontFamily = family,
            fontSize = size,
            lineHeight = lineHeight,
            fontWeight = weight,
            textAlign = align,
            style = TextStyle(textIndent = TextIndent(firstLine = indent.em)),
        )
        Text(
            text = strings.t("settings-preview-quote"),
            color = ink,
            fontFamily = family,
            fontSize = size,
            lineHeight = lineHeight,
            fontWeight = weight,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp),
        )
    }
}

@Composable
private fun PlaceholderLines(color: Color, twoColumns: Boolean = false) {
    if (!twoColumns) {
        PlaceholderColumn(color, Modifier.fillMaxSize())
        return
    }
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaceholderColumn(color, Modifier.weight(1f).fillMaxSize())
        Box(Modifier.width(1.dp).height(46.dp).background(color))
        PlaceholderColumn(color, Modifier.weight(1f).fillMaxSize())
    }
}

@Composable
private fun PlaceholderColumn(color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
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

/**
 * The Highlights page's live preview: the sample sentence on the reading
 * paper with its phrase drawn in the chosen style and colour, as the page
 * draws it (verso-core's tints).
 */
@Composable
internal fun HighlightsPreview(
    settings: PhoneSettings,
    fonts: List<BookFont>,
    appDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val colors = paperPreviewColors(settings.readingTheme(appDark))
    val dark = colors.background.luminance() < 0.5f
    val typography = settings.typography
    val family = rememberBookFontFamily(fonts.firstOrNull { it.name == effectiveTypeface(typography.font, false) })
    val sizeDp = (typography.sizePt * 160f / 72f).dp
    val size = with(LocalDensity.current) { sizeDp.toSp() }
    val mark = settings.highlight
    val before = strings.t("settings-highlight-preview-before") + " "
    val text = buildAnnotatedString {
        append(before)
        val fill = if (mark.style == HighlightStyle.Highlight) highlightFill(mark.color, dark) else Color.Unspecified
        withStyle(SpanStyle(background = fill)) { append(strings.t("settings-highlight-preview-mark")) }
    }
    val line = highlightLine(mark.color, dark)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Box(modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
        PreviewCard(colors.background, colors.text.copy(alpha = 0.16f), 88.dp, dimAlpha(settings.brightness)) {
            Text(
                text = text,
                color = colors.text,
                fontFamily = family,
                fontSize = size,
                lineHeight = size * (typography.lineSpacing / 100f),
                onTextLayout = { layout = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .drawWithContent {
                        drawContent()
                        val laid = layout ?: return@drawWithContent
                        if (mark.style == HighlightStyle.Highlight) return@drawWithContent
                        markedLines(laid, before.length, laid.layoutInput.text.length).forEach { area ->
                            val share = if (mark.style == HighlightStyle.Underline) 0.9f else 0.55f
                            val y = area.top + area.height * share
                            drawLine(line, Offset(area.left, y), Offset(area.right, y), (area.height * 0.06f).coerceAtLeast(1f))
                        }
                    },
            )
        }
    }
}

/** The area characters [start] until [end] take on each line of [layout]. */
private fun markedLines(layout: TextLayoutResult, start: Int, end: Int): List<Rect> =
    (start until end).groupBy(layout::getLineForOffset).values.map { offsets ->
        val boxes = offsets.map(layout::getBoundingBox)
        Rect(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom })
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