package com.kmpgaraj.xprinter_label

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.withContext
import kotlin.math.min

/*
 * A 4 x 6 inch (portrait) courier shipping label, in black and white only.
 *
 *  - ShippingLabelData   what is printed. An empty field stays blank, so it can be written by hand.
 *  - ShippingLabel       the label itself, designed on a 400 x 600 dp sheet (100 dp = 1 inch).
 *  - ShippingLabelSheet  the label scaled to fill any space, for the screen preview and for printing.
 *  - renderShippingLabelBitmap   turns the label into a Bitmap for the thermal printer.
 */

/** Everything printed on the label. An empty field is left blank on purpose. */
data class ShippingLabelData(
    val senderName: String = "",
    val senderTel: String = "",
    val issuedDate: String = "",
    val orderNo: String = "",
    val receiverName: String = "",
    val address: String = "",
    val phone1: String = "",
    val phone2: String = "",
    val district: String = "",
    val nearestCity: String = "",
    val description: String = "",
    val weight: String = "",
    val codAmount: String = ""
)

// ---- Look ----

private val Ink = Color.Black
private val Paper = Color.White

/** The design sheet: 4 x 6 in at 100 dp per inch. Everything below is sized on it. */
private val SheetWidth = 400.dp
private val SheetHeight = 600.dp

/** Blank edge around the frame, so a roll that sits a little off does not cut the frame. */
private val SheetMargin = 8.dp
private val FrameStroke = 3.dp
private val RuleStroke = 2.dp
private val CodStroke = 3.dp
private val StickerStroke = 2.dp

/** Space between the text of a row and the lines around it, so text never touches a line. */
private val SidePadding = 10.dp
private val RowPadding = 5.dp

private val BodySize = 13.sp
private val CourierSize = 9.5.sp
private val HeadingSize = 16.sp
private val SenderNameSize = 19.sp

/** The courier's own details, the same on every label. */
private const val COURIER_ADDRESS = "No. 25, Epitamulla Road, Pita Kotte."
private const val COURIER_TEL = "+94 117 886 786"
private const val COURIER_WEB = "koombiyodelivery.lk"
private const val COURIER_EMAIL = "info@koombiyodelivery.com"

/** Black text in the system default font. The line height is fixed so every row has a known height. */
private fun textStyle(size: TextUnit, bold: Boolean = false, italic: Boolean = false) = TextStyle(
    color = Ink,
    fontSize = size,
    lineHeight = size * 1.3f,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
)

// ---- The label ----

/**
 * The label, filling the space it is given (give it a 2:3 shape, or use [ShippingLabelSheet]).
 * Top to bottom, with a line between rows and a frame around everything: the courier,
 * the sender, the receiver, the parcel, cash on delivery and the proof of delivery.
 * [senderLogo] replaces the built-in logo when it is set.
 */
@Composable
fun ShippingLabel(
    data: ShippingLabelData,
    modifier: Modifier = Modifier,
    senderLogo: Bitmap? = null
) {
    // The white sheet, with a blank edge around the frame.
    Box(modifier.background(Paper).padding(SheetMargin)) {
        Column(Modifier.fillMaxSize().border(FrameStroke, Ink)) {
            CourierRow()
            Rule()
            SenderRow(data, senderLogo)
            Rule()
            // The receiver is the row that takes whatever height the others leave.
            ReceiverRow(data, Modifier.weight(1f))
            Rule()
            ParcelRow(data)
            Rule()
            CodRow(data.codAmount)
            Rule()
            ProofRow()
        }
    }
}

/** A full-width line between two rows. */
@Composable
private fun Rule() {
    Box(Modifier.fillMaxWidth().height(RuleStroke).background(Ink))
}

/**
 * The one field used all over the label: a label and its value, with no line to write on.
 * An empty value just leaves a gap. [boldItalicLabel] is the courier style (bold-italic label,
 * normal value). With a [labelWidth] the label is right-aligned in that width, which lines
 * a short label up under a longer one.
 */
@Composable
private fun Field(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    size: TextUnit = BodySize,
    boldItalicLabel: Boolean = false,
    labelWidth: Dp = Dp.Unspecified,
    maxLines: Int = 1,
    minLines: Int = 1
) {
    Row(modifier) {
        val aligned = labelWidth.isSpecified
        BasicText(
            text = label,
            style = textStyle(size, bold = boldItalicLabel, italic = boldItalicLabel)
                .copy(textAlign = if (aligned) TextAlign.End else TextAlign.Unspecified),
            modifier = if (aligned) Modifier.width(labelWidth) else Modifier
        )
        Spacer(Modifier.width(4.dp))
        BasicText(
            text = value,
            style = textStyle(size),
            maxLines = maxLines,
            minLines = minLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Phone No. 01, with 02 under it so the two colons line up. */
@Composable
private fun PhoneFields(phone1: String, phone2: String, size: TextUnit) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val firstLabel = "Phone No. 01 :"
    val labelWidth = with(density) { measurer.measure(firstLabel, textStyle(size)).size.width.toDp() }
    Column {
        Field(firstLabel, phone1, size = size)
        Field("02 :", phone2, size = size, labelWidth = labelWidth)
    }
}

/** The courier's logo and contact details, in the courier style. */
@Composable
private fun CourierRow() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SidePadding, vertical = RowPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LogoImage(ImageBitmap.imageResource(R.drawable.koombiyo_logo), Modifier.width(100.dp).height(40.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Field("Address :", COURIER_ADDRESS, size = CourierSize, boldItalicLabel = true)
            Field("Tel :", COURIER_TEL, size = CourierSize, boldItalicLabel = true)
            Field("Web :", COURIER_WEB, size = CourierSize, boldItalicLabel = true)
            Field("Email :", COURIER_EMAIL, size = CourierSize, boldItalicLabel = true)
        }
    }
}

/** The sender's logo, name (bold and bigger) and tel, then the issued date and the order number. */
@Composable
private fun SenderRow(data: ShippingLabelData, senderLogo: Bitmap?) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = SidePadding, vertical = RowPadding),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val logo = senderLogo?.asImageBitmap() ?: ImageBitmap.imageResource(R.drawable.default_logo)
            LogoImage(logo, Modifier.size(66.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                // One line, so a long name never takes room from the rows below. It shrinks to fit.
                BasicText(
                    text = data.senderName,
                    style = textStyle(SenderNameSize, bold = true),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = SenderNameSize)
                )
                Field("Tel :", data.senderTel, boldItalicLabel = true)
            }
        }
        Field("Issued Date :", data.issuedDate)
        Field("Order No. :", data.orderNo)
    }
}

/** The receiver: name, address (three lines of room), phones, district and nearest city. */
@Composable
private fun ReceiverRow(data: ShippingLabelData, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().clipToBounds().padding(horizontal = SidePadding, vertical = RowPadding),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Field("Receiver Name :", data.receiverName, maxLines = 2)
        Field("Address :", data.address, maxLines = 3, minLines = 3)
        PhoneFields(data.phone1, data.phone2, BodySize)
        Field("District :", data.district)
        Field("Nearest City :", data.nearestCity)
    }
}

@Composable
private fun ParcelRow(data: ShippingLabelData) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = SidePadding, vertical = RowPadding),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Field("Description :", data.description, maxLines = 2)
        Field("Weight :", data.weight)
    }
}

/** Cash on delivery, in a box with a thick border. The label always prints "Rs." before the amount. */
@Composable
private fun CodRow(codAmount: String) {
    Box(Modifier.fillMaxWidth().padding(horizontal = SidePadding, vertical = RowPadding)) {
        Row(
            Modifier
                .fillMaxWidth()
                .border(CodStroke, Ink)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicText("COD AMOUNT", style = textStyle(HeadingSize, bold = true))
            Spacer(Modifier.width(8.dp))
            BasicText(
                text = rupees(codAmount),
                style = textStyle(HeadingSize).copy(textAlign = TextAlign.End),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** "Rs." in front of the amount, unless it was typed with one. Empty stays "Rs." with room to write. */
private fun rupees(amount: String): String {
    val text = amount.trim()
    return when {
        text.isEmpty() -> "Rs."
        text.startsWith("rs", ignoreCase = true) -> text
        else -> "Rs. $text"
    }
}

/** Blank lines for the receiver to fill in by hand, and an empty box for the courier's sticker. */
@Composable
private fun ProofRow() {
    Row(Modifier.fillMaxWidth().padding(horizontal = SidePadding, vertical = RowPadding)) {
        Column(Modifier.weight(1f)) {
            BasicText("PROOF OF DELIVERY", style = textStyle(HeadingSize, bold = true))
            Spacer(Modifier.height(2.dp))
            listOf("Name :", "NIC Number :", "Date :", "Signature :").forEach { caption ->
                // Room above each line to write in.
                Field(caption, "", Modifier.padding(top = 4.dp))
            }
        }
        Box(
            Modifier.width(118.dp).height(70.dp).border(StickerStroke, Ink),
            contentAlignment = Alignment.TopCenter
        ) {
            BasicText("Sticker", style = textStyle(10.sp), modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** A logo picture, kept in shape and as sharp as it can be when it is made smaller. */
@Composable
private fun LogoImage(bitmap: ImageBitmap, modifier: Modifier) {
    val painter = remember(bitmap) { BitmapPainter(bitmap, filterQuality = FilterQuality.High) }
    Image(painter, contentDescription = null, modifier = modifier, contentScale = ContentScale.Fit)
}

// ---- Fitting the label to a space ----

/**
 * The label as large as fits in the space it is given, keeping its 2:3 shape, centred on white.
 * Everything scales with the label and ignores the system font size, so a label looks the
 * same on the screen and on paper. Needs a bounded size, e.g. `Modifier.size(...)`.
 */
@Composable
fun ShippingLabelSheet(
    data: ShippingLabelData,
    modifier: Modifier = Modifier,
    senderLogo: Bitmap? = null
) {
    BoxWithConstraints(modifier.background(Paper), contentAlignment = Alignment.Center) {
        // Pixels per design dp: the largest sheet that fits both ways.
        val scale = min(constraints.maxWidth / SheetWidth.value, constraints.maxHeight / SheetHeight.value)
        CompositionLocalProvider(LocalDensity provides Density(density = scale, fontScale = 1f)) {
            ShippingLabel(data, Modifier.size(SheetWidth, SheetHeight), senderLogo)
        }
    }
}

// ---- Rendering to a Bitmap for the printer ----

/**
 * Draws the label into a [widthPx] x [heightPx] Bitmap on white, ready for a thermal
 * printer (for a 203 dpi printer, 8 pixels per millimetre).
 *
 * Compose can only draw inside a window, so the label is composed in a hidden view
 * added to the window of [host] for a moment, drawn into the Bitmap, and removed again.
 * Call it while the screen is showing, for example from a button press.
 *
 * @param host any view that is attached to a window, e.g. `LocalView.current`.
 */
suspend fun renderShippingLabelBitmap(
    host: View,
    data: ShippingLabelData,
    widthPx: Int,
    heightPx: Int,
    senderLogo: Bitmap? = null
): Bitmap = withContext(Dispatchers.Main) {
    val root = host.rootView as ViewGroup
    val labelView = ComposeView(host.context).apply {
        // Laid out and drawn, but never shown on screen.
        visibility = View.INVISIBLE
        setContent { ShippingLabelSheet(data, Modifier.fillMaxSize(), senderLogo) }
    }
    root.addView(labelView, FrameLayout.LayoutParams(widthPx, heightPx))
    try {
        // One frame to compose and lay the label out, one more to be sure it is complete.
        awaitFrame()
        awaitFrame()
        createBitmap(widthPx, heightPx).also { bitmap ->
            bitmap.eraseColor(AndroidColor.WHITE)
            labelView.draw(Canvas(bitmap))
        }
    } finally {
        root.removeView(labelView)
    }
}

// ---- Previews ----

private val SampleLabel = ShippingLabelData(
    senderName = "SCENTEDSAIL PVT",
    senderTel = "077 000 0000",
    issuedDate = "20/12/2026",
    orderNo = "10234",
    receiverName = "Nimali Perera",
    address = "No. 12, Temple Road,\nNugegoda",
    phone1 = "077 123 4567",
    phone2 = "071 765 4321",
    district = "Colombo",
    nearestCity = "Nugegoda",
    description = "Perfume (50 ml)",
    weight = "1 kg",
    codAmount = "3,450.00"
)

/** Every field filled in. */
@Preview(widthDp = 400, heightDp = 600, showBackground = true)
@Composable
private fun ShippingLabelFilledPreview() {
    ShippingLabel(SampleLabel, Modifier.size(SheetWidth, SheetHeight))
}

/** Only the sender filled in, as it prints when everything else is written by hand. */
@Preview(widthDp = 400, heightDp = 600, showBackground = true)
@Composable
private fun ShippingLabelBlankPreview() {
    ShippingLabel(
        ShippingLabelData(senderName = "SCENTEDSAIL PVT"),
        Modifier.size(SheetWidth, SheetHeight)
    )
}
