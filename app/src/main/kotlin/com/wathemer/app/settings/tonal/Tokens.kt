// The Tonal design's colours, type, shapes and sizes; every tonal composable takes its values from here.
package com.wathemer.app.settings.tonal

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wathemer.app.settings.components.AppAccent
import com.wathemer.app.settings.components.Palette

/** Coral is the app's own accent and is never read from the user's WhatsApp theme. */
object TonalColors {
    val Bg = Palette.Bg
    val Tile = Color(0xFF1A1A1A)
    val Raised = Color(0xFF1E1E1E)
    val Menu = Color(0xFF232323)

    val Coral = AppAccent
    val CoralDeep = Color(0xFFC24E42)
    val CoralBright = Color(0xFFE07C6F)
    val CoralTonal = AppAccent.copy(alpha = 0.18f)
    val CoralTonalSoft = AppAccent.copy(alpha = 0.12f)

    val Fg = Palette.Fg
    val Muted = Palette.FgMuted
    val Subtle = Palette.FgSubtle
    val Line9 = Palette.Rule
    val Line14 = Palette.RuleStrong

    val Track = Color(0xFF2E2E2E)
    val SwitchOff = Color(0xFF232323)
    val SwitchThumbOn = Color(0xFF141414)
    val PreviewBg = Color(0xFF101010)
    val ChipGlobal = Color.White.copy(alpha = 0.07f)
    val ChipNeutral = Color.White.copy(alpha = 0.06f)
    val ChipNeutralFg = Color.White.copy(alpha = 0.72f)
    val MovedTitle = Color(0xFFF4C7BF)
    val MovedText = Color.White.copy(alpha = 0.82f)
    val MovedClose = Color.White.copy(alpha = 0.70f)
    val SnackBg = Color(0xFFE6E1E1)
    val SnackText = Color(0xFF1A1A1A)
    val Scrim = Color.Black.copy(alpha = 0.55f)
    val SheetHandle = Color.White.copy(alpha = 0.28f)
    val CaptionBg = Color.Black.copy(alpha = 0.35f)
    val CheckerDark = Color(0xFF555555)
    val CheckerLight = Color(0xFF888888)
    val SatRailStart = Color(0xFF808080)
    val DotRing = Color.Black.copy(alpha = 0.40f)
    val KnobRing = Color.Black.copy(alpha = 0.35f)
    val PressOverlay = Color.White.copy(alpha = 0.085f)
    val HoverOverlay = Color.White.copy(alpha = 0.045f)
    val Error = Color(0xFFE0796C)
}

/** Where a tile sits in its group; the position decides which corners are round. */
enum class TilePosition { First, Middle, Last, Only }

object TonalShapes {
    val Outer = 24.dp
    val Inner = 6.dp
    val First = RoundedCornerShape(Outer, Outer, Inner, Inner)
    val Middle = RoundedCornerShape(Inner)
    val Last = RoundedCornerShape(Inner, Inner, Outer, Outer)
    val Only = RoundedCornerShape(Outer)

    fun of(position: TilePosition): Shape = when (position) {
        TilePosition.First -> First
        TilePosition.Middle -> Middle
        TilePosition.Last -> Last
        TilePosition.Only -> Only
    }
}

object TonalDims {
    /** True makes a main switch that is off also stop touches on the rest of its page. */
    const val BlockWhenMainSwitchOff = false
    const val DimmedAlpha = 0.38f

    // ── Page and blocks ──
    val PageSide = 16.dp
    val PageBottom = 28.dp
    val BlockGap = 18.dp
    val HeadingGap = 10.dp
    val HeadingStart = 16.dp
    val HeadingTopRoot = 6.dp
    val HeadingTop = 2.dp
    val TileGap = 2.dp

    // ── Top bar and large title ──
    val BarHeight = 64.dp
    val BarSide = 4.dp
    val BarButton = 48.dp
    val BarGlyph = 24.dp
    val BarTitleStartBack = 2.dp
    val BarTitleStart = 20.dp
    val BarHairlineAfter = 3.dp
    val TitleCollapseStart = 6.dp
    val TitleCollapseTrim = 14.dp
    val TitleRise = 6.dp
    val LargeSide = 24.dp
    val LargeTop = 4.dp
    val LargeTopRoot = 2.dp
    val LargeBottom = 14.dp
    val WordmarkBox = 36.dp
    val WordmarkLarge = 32.dp
    val WordmarkSmall = 20.dp

    // ── Rows ──
    val RowMin = 72.dp
    val RowMinCompact = 56.dp
    val RowPadV = 12.dp
    val RowPadVCompact = 10.dp
    val RowPadH = 18.dp
    val RowGap = 16.dp
    val RowTextGap = 2.dp
    val RowMainPadV = 2.dp
    val ChipSize = 40.dp
    val ChipGlyph = 22.dp
    val StatePadStart = 6.dp
    const val StateMaxShare = 0.6f
    val InlineNotePadH = 18.dp
    val InlineNotePadBottom = 16.dp
    val InlineNoteOffset = (-6).dp
    val NoteGap = 10.dp
    val NoteSide = 16.dp
    val NoteGlyph = 18.dp
    val NoteGlyphTop = 1.dp

    // ── Main switch bar ──
    val MainMin = 72.dp
    val MainRadius = 36.dp
    val MainPadV = 10.dp
    val MainPadStart = 24.dp
    val MainPadEnd = 14.dp
    val MainGap = 14.dp
    val MainTextGap = 1.dp

    // ── Slider ──
    val SliderPadTop = 14.dp
    val SliderPadH = 20.dp
    val SliderPadBottom = 20.dp
    val SliderTitleGap = 14.dp
    val SliderTrack = 16.dp
    val SliderTrackRadius = 8.dp
    val SliderHandleHeight = 44.dp
    val SliderGap = 4.dp
    val BubbleRadius = 10.dp
    val BubblePadV = 4.dp
    val BubblePadH = 9.dp
    val BubbleRise = 10.dp
    val BubbleEdge = 14.dp

    // ── Colour row and presets ──
    val SwatchSize = 36.dp
    val SwatchRing = 1.dp
    val SwatchChecker = 10.dp
    val ColourRowGap = 16.dp
    val GlobalChipRadius = 8.dp
    val GlobalChipPadV = 6.dp
    val GlobalChipPadH = 12.dp
    val ResetSize = 40.dp
    val ResetGlyph = 20.dp
    val PresetGap = 10.dp
    val PresetHeight = 84.dp
    val PresetRadius = 20.dp
    val PresetNamePadV = 6.dp
    val PresetNamePadH = 4.dp
    val RingWidth = 1.dp
    val RingSelected = 2.dp
    val BadgeSize = 20.dp
    val BadgeCheck = 13.dp
    val PresetBadgeInset = 7.dp

    // ── Preview card ──
    val PreviewRadius = 28.dp
    val PreviewRoot = 248.dp
    val PreviewPage = 196.dp
    val PreviewPicker = 186.dp
    val PreviewMaxWidth = 480.dp

    // ── Search ──
    val SearchPillHeight = 56.dp
    val SearchPillPadH = 22.dp
    val SearchPillGap = 14.dp
    val SearchPillGlyph = 22.dp
    val SearchFieldHeight = 52.dp
    val SearchFieldPadStart = 6.dp
    val SearchFieldPadEnd = 10.dp
    val SearchMagnifierBox = 44.dp
    val SearchTopPadV = 12.dp
    val SearchTopPadH = 10.dp
    val SearchTopGap = 4.dp
    val ResultsPadTop = 4.dp
    val ResultsPadH = 16.dp
    val ResultsPadBottom = 24.dp
    val ResultPadV = 14.dp
    val ResultPadH = 18.dp
    val ResultGap = 3.dp
    val SearchEmptyPadV = 48.dp
    val SearchInputPadH = 6.dp
    val ResultPathGap = 6.dp

    // ── What moved ──
    val MovedRadius = 24.dp
    val MovedPadV = 18.dp
    val MovedPadH = 20.dp
    val MovedTitleEnd = 28.dp
    val MovedTitleGap = 8.dp
    val MovedLineGap = 6.dp
    val MovedLineStart = 16.dp
    val MovedBullet = 5.dp
    val MovedBulletDrop = 1.dp
    val MovedClose = 32.dp
    val MovedCloseInset = 10.dp
    val MovedCloseGlyph = 18.dp
    const val MovedScaleTo = 0.97f

    // ── Pickers and lists ──
    val GridColumns = 3
    val GridGap = 10.dp
    val CellRadius = 20.dp
    val CellArt = 76.dp
    val CellLabelTop = 7.dp
    val CellLabelH = 4.dp
    val CellLabelBottom = 9.dp
    val CellBadgeInset = 8.dp
    val CellArtInset = 8.dp
    val CellArtRadius = CellRadius - CellArtInset
    val SideSwitchHeight = 44.dp
    val SideSwitchCheck = 16.dp
    val FontRowGap = 14.dp
    val LeadSize = 44.dp
    val LeadRadius = 12.dp

    // ── Colour sheet ──
    val SheetRadius = 28.dp
    val SheetPadTop = 10.dp
    val SheetPadH = 22.dp
    val SheetPadBottom = 22.dp
    const val SheetMaxFraction = 0.94f
    val HandleWidth = 32.dp
    val HandleHeight = 4.dp
    val HandleTop = 2.dp
    val HandleBottom = 14.dp
    val SheetTitleGap = 16.dp
    const val SvAspect = 1.9f
    val SvRadius = 16.dp
    val SvGap = 20.dp
    val SvDot = 20.dp
    val SvDotBorder = 3.dp
    val RailHeight = 8.dp
    val RailKnob = 18.dp
    val RailLabelGap = 8.dp
    val RailGap = 16.dp
    val RailChecker = 6.dp
    val RecentSize = 36.dp
    val RecentGap = 10.dp
    val RecentLabelGap = 12.dp
    val RecentsBottom = 18.dp
    val CompareHeight = 52.dp
    val CaptionRadius = 8.dp
    val CaptionPadH = 8.dp
    val CaptionPadV = 2.dp
    val CompareGap = 20.dp
    val ButtonHeight = 48.dp
    val ButtonGap = 12.dp

    // ── Gradient side of the colour sheet ──
    val ModeGap = 18.dp
    val StripHeight = 96.dp
    val StripRadius = 16.dp
    val PairLabelGap = 8.dp
    val PairsBottom = 20.dp
    val StopPad = 8.dp
    val StopGap = 10.dp
    val StopsGap = 14.dp
    val SwapSize = 40.dp
    val SwapGlyph = 20.dp
    val DirSize = 44.dp
    val DirRadius = 12.dp
    val DirGap = 10.dp
    val DirGlyph = 20.dp
    val DirRing = 1.5.dp
    val ModeArt = 44.dp
    val SheetNoteGap = 14.dp

    // ── Dialog, menu and snackbar ──
    val DialogMargin = 24.dp
    val DialogMaxWidth = 560.dp
    val DialogRadius = 28.dp
    val DialogPad = 24.dp
    val DialogTitleGap = 6.dp
    val DialogSupportGap = 20.dp
    val HexFieldHeight = 56.dp
    val HexFieldRadius = 8.dp
    val HexFieldPadH = 14.dp
    val HexFieldGap = 2.dp
    val HexSwatch = 28.dp
    val HexSwatchRadius = 6.dp
    val HexSwatchGap = 8.dp
    val TextButtonMin = 72.dp
    val TextButtonPadH = 16.dp
    val TextButtonGap = 8.dp
    val MenuMinWidth = 220.dp
    val MenuEdge = 8.dp
    val MenuRadius = 16.dp
    val MenuPad = 8.dp
    val MenuItemHeight = 48.dp
    val MenuItemPadH = 14.dp
    val MenuItemRadius = 10.dp
    val MenuTick = 20.dp
    val MenuShadow = 8.dp
    val SnackSide = 16.dp
    val SnackBottom = 18.dp
    val SnackRadius = 12.dp
    val SnackPadV = 15.dp
    val SnackPadH = 18.dp
    val SnackShadow = 6.dp

    // ── Motion ──
    val SlideDistance = 30.dp
    const val SlideMillis = 300
    const val DimMillis = 250
    const val BubbleMillis = 130
    const val BubbleScaleFrom = 0.6f
    const val BarMillis = 200
    const val SearchFadeMillis = 200
    const val MovedFadeMillis = 200
    const val MovedScaleMillis = 250
    const val FlashMillis = 1300
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Decelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
}

object TonalType {
    // CSS line height splits the extra space evenly above and below the line.
    private val Css = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

    private fun style(
        size: Float,
        weight: Int,
        color: Color,
        spacing: Float = 0f,
        line: Float = 0f,
        tabular: Boolean = false,
    ) = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = size.sp,
        fontWeight = FontWeight(weight),
        letterSpacing = spacing.sp,
        lineHeight = if (line > 0f) line.sp else TextUnit.Unspecified,
        lineHeightStyle = if (line > 0f) Css else null,
        fontFeatureSettings = if (tabular) "tnum" else null,
        color = color,
    )

    val BarTitle = style(20f, 500, TonalColors.Fg, spacing = 0.1f)
    // Unused while the wordmark stands in for the root title.
    val LargeRoot = style(32f, 400, TonalColors.Fg, spacing = -0.2f, line = 36f)
    val LargeSub = style(28f, 400, TonalColors.Fg, spacing = -0.2f, line = 31f)

    val RowTitle = style(17f, 500, TonalColors.Fg, spacing = 0.1f)
    val RowSub = style(14f, 400, TonalColors.Muted, line = 18f)
    val RowState = style(14f, 400, TonalColors.Muted)
    val RowStateOn = style(14f, 500, TonalColors.CoralBright)

    val SliderTitle = style(16f, 500, TonalColors.Fg)
    val SliderValue = style(15f, 500, TonalColors.CoralBright, tabular = true)
    val Bubble = style(13f, 600, Color.White, tabular = true)

    val Heading = style(14f, 600, TonalColors.Coral, spacing = 0.2f)
    val HeadingRoot = style(14f, 600, TonalColors.Coral, spacing = 0.3f, line = 19f)
    val MainTitle = style(20f, 500, TonalColors.Fg, spacing = 0.1f)
    val MainSub = style(13.5f, 400, TonalColors.Muted)
    val Note = style(14f, 400, TonalColors.Muted, line = 20f)
    val NoteInline = style(13.5f, 400, TonalColors.Muted, line = 19f)

    val Chip = style(13f, 500, TonalColors.Muted)
    val PresetName = style(13f, 500, TonalColors.Fg)
    val PickLabel = style(12.5f, 400, TonalColors.Muted)
    val PickLabelSelected = style(12.5f, 500, TonalColors.Fg)
    val Segment = style(14f, 500, TonalColors.Fg)
    val SegmentSelected = style(14f, 500, TonalColors.CoralBright)

    val SearchInput = style(16f, 400, TonalColors.Fg)
    val SearchHint = style(16f, 400, TonalColors.Muted)
    val ResultTitle = style(16f, 500, TonalColors.Fg, line = 21f)
    val ResultPath = style(13f, 400, TonalColors.Muted, line = 17f)
    val SearchEmpty = style(15f, 400, TonalColors.Muted, line = 20f)

    val SheetTitle = style(22f, 500, TonalColors.Fg, line = 30f)
    val RailLabel = style(13f, 400, TonalColors.Muted, line = 17f)
    val RailValue = style(13f, 500, TonalColors.Fg, line = 17f)
    val CompareCaption = style(12f, 600, Color.White, line = 16f)
    val Button = style(15f, 600, TonalColors.Fg)
    val StopName = style(14f, 500, TonalColors.Fg, line = 18f)
    val StopHex = style(12f, 400, TonalColors.Muted, line = 16f, tabular = true)

    val DialogTitle = style(24f, 500, TonalColors.Fg, line = 32f)
    val DialogSupport = style(14f, 400, TonalColors.Muted, line = 19f)
    val DialogAction = style(16f, 400, TonalColors.Fg)
    val HexInput = style(18f, 400, TonalColors.Fg, spacing = 1f, tabular = true)
    val HexPrefix = style(18f, 400, TonalColors.Muted, tabular = true)
    val Menu = style(15f, 400, TonalColors.Fg)

    val FontName = style(20f, 400, TonalColors.Fg, line = 24f)
    val FontSample = style(13.5f, 400, TonalColors.Muted)
    val Snack = style(14.5f, 500, TonalColors.SnackText, line = 19.5f)
    val MovedTitleStyle = style(16f, 600, TonalColors.MovedTitle, line = 21f)
    val MovedLine = style(14f, 400, TonalColors.MovedText, line = 19f)

    // The theme store: tab strip, cards, shelves and item titles.
    val TabLabel = style(14f, 500, TonalColors.Muted, spacing = 0.1f)
    val TabLabelSelected = style(14f, 500, TonalColors.Fg, spacing = 0.1f)
    val TabCount = style(12f, 500, TonalColors.Subtle)
    val TabCountSelected = style(12f, 500, TonalColors.Muted)
    val CardName = style(14f, 500, TonalColors.Fg, spacing = 0.1f)
    val CardState = style(12.5f, 500, TonalColors.CoralBright)
    val ShelfTitle = style(20f, 500, TonalColors.Fg, spacing = 0.1f)
    val TextAction = style(14f, 500, TonalColors.CoralBright)
    val ItemTitle = style(24f, 500, TonalColors.Fg, spacing = -0.1f)
    val Pill = style(11.5f, 600, TonalColors.CoralBright)
}
