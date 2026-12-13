// The Donate page: three ways to support the app, each folded until tapped.
package com.wathemer.app.settings.pages

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wathemer.app.R
import com.wathemer.app.settings.nav.Screen
import com.wathemer.app.settings.registry.Setting
import com.wathemer.app.settings.tonal.DialogButtons
import com.wathemer.app.settings.tonal.DialogTextButton
import com.wathemer.app.settings.tonal.Glyph
import com.wathemer.app.settings.tonal.GlyphIcon
import com.wathemer.app.settings.tonal.LocalPageHost
import com.wathemer.app.settings.tonal.TonalColors
import com.wathemer.app.settings.tonal.TonalDims
import com.wathemer.app.settings.tonal.TonalPage
import com.wathemer.app.settings.tonal.TonalType
import com.wathemer.app.settings.tonal.foldRow

private const val COFFEE_URL = "https://buymeacoffee.com/ayane04"
private const val USDC_ADDRESS = "0x3a6630489148ae72c058C9dF4a8317Db5d313eEC"
private const val USDC_WARNING =
    "This is an Ethereum network address. Do not send USDC over any other network to this address or your funds may be lost."

private val QrSide = 224.dp
private val QrRadius = 12.dp
private val BodyGap = 8.dp
private val ValueText = TonalType.RowState.copy(color = TonalColors.Fg)
private val AddressText = ValueText.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp)

@Composable
fun DonatePage() {
    val host = LocalPageHost.current
    val context = LocalContext.current
    var upi by rememberSaveable { mutableStateOf(false) }
    var coffee by rememberSaveable { mutableStateOf(false) }
    var usdc by rememberSaveable { mutableStateOf(false) }
    TonalPage(Screen.Donate) {
        group {
            foldRow(Setting.DONATE_UPI, Glyph.Qr, { upi }, { upi = !upi }) {
                FoldBody(centred = true) {
                    // Unfiltered, so the code's squares keep hard edges for a camera.
                    Image(
                        ImageBitmap.imageResource(R.drawable.donate_upi_qr),
                        contentDescription = "UPI QR code",
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.size(QrSide).clip(RoundedCornerShape(QrRadius)),
                    )
                    Text("Scan with any UPI app", style = TonalType.RowSub)
                }
            }
            foldRow(Setting.DONATE_BUY_ME_A_COFFEE, Glyph.Coffee, { coffee }, { coffee = !coffee }) {
                FoldBody {
                    Text(COFFEE_URL, style = ValueText)
                    DialogButtons { DialogTextButton("Open", { openLink(context, COFFEE_URL, host.onMessage) }, strong = true) }
                }
            }
            foldRow(Setting.DONATE_USDC, Glyph.Eth, { usdc }, { usdc = !usdc }) {
                FoldBody {
                    Text(USDC_ADDRESS, style = AddressText)
                    Row(horizontalArrangement = Arrangement.spacedBy(TonalDims.NoteGap)) {
                        GlyphIcon(Glyph.Info, TonalColors.Subtle, TonalDims.NoteGlyph, Modifier.padding(top = TonalDims.NoteGlyphTop))
                        Text(USDC_WARNING, style = TonalType.Note)
                    }
                    DialogButtons {
                        DialogTextButton(
                            "Copy address",
                            { host.onMessage(if (copyToClipboard(context, USDC_ADDRESS, "USDC address")) "Copied the USDC address" else "Couldn't copy the address.") },
                            strong = true,
                        )
                    }
                }
            }
        }
    }
}

/** What an open fold shows, under its title and clear of its chip, or [centred] in the tile. */
@Composable
private fun FoldBody(centred: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val start = if (centred) TonalDims.RowPadH else TonalDims.RowPadH + TonalDims.ChipSize + TonalDims.RowGap
    Column(
        Modifier.fillMaxWidth().padding(start = start, end = TonalDims.RowPadH, bottom = TonalDims.RowPadV),
        verticalArrangement = Arrangement.spacedBy(BodyGap),
        horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start,
        content = content,
    )
}
