package com.kmpgaraj.xprinter_label

import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kmpgaraj.xprinter_label.printer.LabelBitmapRenderer
import com.kmpgaraj.xprinter_label.printer.LabelContent
import com.kmpgaraj.xprinter_label.printer.LabelJob
import com.kmpgaraj.xprinter_label.printer.Parcel
import com.kmpgaraj.xprinter_label.printer.Receiver
import com.kmpgaraj.xprinter_label.printer.Sender
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Renders the shipping label offscreen, the way printing does, and checks the Bitmap.
 * The pictures are saved in the app's external files folder (named after each case),
 * so the labels can be looked at.
 */
@RunWith(AndroidJUnit4::class)
class ShippingLabelRenderTest {

    private val everything = ShippingLabelData(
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

    /** The longest text each field is likely to get, to see that nothing runs into a line or off the bottom. */
    private val longest = everything.copy(
        senderName = "SCENTEDSAIL INTERNATIONAL TRADING PVT LTD",
        receiverName = "Mrs. Dilani Kumari Wickramasinghe Perera Senanayake",
        address = "No. 125/3B, Sri Dharmarama Mawatha, Kalubowila, Dehiwala-Mount Lavinia, Western Province",
        description = "Perfume (50 ml) x 2, Body mist (100 ml) x 3, Gift box, Travel pouch and a free sample set",
        codAmount = "Rs. 1,234,567.00"
    )

    @Test
    fun filledLabelIsDrawnAtTheRequestedSize() {
        val bitmap = render(everything, "filled")
        assertEquals(800, bitmap.width)
        assertEquals(1200, bitmap.height)
        assertBlackAndWhiteWithInk(bitmap)
    }

    @Test
    fun blankLabelIsDrawnToo() {
        val bitmap = render(ShippingLabelData(senderName = "SCENTEDSAIL PVT"), "blank")
        assertBlackAndWhiteWithInk(bitmap)
    }

    @Test
    fun longTextIsDrawn() {
        assertBlackAndWhiteWithInk(render(longest, "longest"))
    }

    @Test
    fun smallerLabelIsScaledToFit() {
        // 9 x 13.5 cm is the smallest address label.
        val bitmap = render(everything, "smaller", widthPx = 720, heightPx = 1080)
        assertEquals(720, bitmap.width)
        assertEquals(1080, bitmap.height)
        assertBlackAndWhiteWithInk(bitmap)
    }

    /** The printing path: the rendered label goes through the row builder, as it does for several columns. */
    @Test
    fun renderedLabelIsRepeatedAcrossTheColumnsOfARow() {
        val label = render(everything, "columns")
        val job = LabelJob(
            content = LabelContent.Address(Sender(), Receiver(), Parcel(), rendered = label),
            widthMm = 100,
            heightMm = 150,
            copies = 2,
            columns = 2,
            columnGapMm = 2
        )
        // A full row holds both labels; the last row of an odd count holds one, and the other half stays white.
        val full = LabelBitmapRenderer.render(job)
        assertEquals(202 * LabelBitmapRenderer.DOTS_PER_MM, full.width)
        assertEquals(1200, full.height)
        val half = LabelBitmapRenderer.render(job, labelsInRow = 1)
        assertEquals(full.width, half.width)
        val fullInk = inkIn(full, 0, full.width)
        val halfInk = inkIn(half, 0, half.width)
        assertTrue("one label has ink in both halves", halfInk > 0 && fullInk > halfInk)
        assertEquals("the second column stays white", 0, inkIn(half, full.width / 2 + 8, full.width))
        // The rendered label itself is not used up by building rows (it is printed again for a short last row).
        assertTrue(!label.isRecycled)
    }

    private fun inkIn(bitmap: Bitmap, fromX: Int, toX: Int): Int {
        val row = IntArray(toX - fromX)
        var ink = 0
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, row.size, fromX, y, row.size, 1)
            ink += row.count { Color.luminance(it) < 0.5f }
        }
        return ink
    }

    private fun render(data: ShippingLabelData, name: String, widthPx: Int = 800, heightPx: Int = 1200): Bitmap {
        var host: View? = null
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { host = it.window.decorView }
            val bitmap = runBlocking { renderShippingLabelBitmap(host!!, data, widthPx, heightPx) }
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            File(context.getExternalFilesDir(null), "shipping-label-$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            return bitmap
        }
    }

    /** Only greys (no colour), enough ink to be a label but mostly white paper, and text clear of every line. */
    private fun assertBlackAndWhiteWithInk(bitmap: Bitmap) {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue(
            "the label has colour in it",
            pixels.all { Color.red(it) == Color.green(it) && Color.green(it) == Color.blue(it) }
        )
        val dark = pixels.count { Color.luminance(it) < 0.5f } * 100.0 / pixels.size
        assertTrue("dark pixels: $dark%", dark in 3.0..40.0)
        assertTextClearOfLines(pixels, bitmap.width, bitmap.height)
    }

    /**
     * A line is a row of pixels that is dark nearly all the way across. The few rows just
     * above and just below each one must be white, so no text touches a line, and no text
     * has been cut off by one. The outer 7.5% on each side is left out: it holds the frame's
     * sides and the sides of the COD box, which are not text.
     */
    private fun assertTextClearOfLines(pixels: IntArray, width: Int, height: Int) {
        val skip = width * 3 / 40
        fun darkShare(y: Int): Double {
            var dark = 0
            for (x in skip until width - skip) if (Color.luminance(pixels[y * width + x]) < 0.5f) dark++
            return dark.toDouble() / (width - 2 * skip)
        }
        val isLine = BooleanArray(height) { darkShare(it) > 0.95 }
        val clearRows = (height / 300).coerceAtLeast(3)
        var y = 0
        while (y < height) {
            if (!isLine[y]) {
                y++
                continue
            }
            val top = y
            while (y < height && isLine[y]) y++
            val bottom = y - 1
            for (step in 1..clearRows) {
                for (row in listOf(top - step, bottom + step)) {
                    if (row in 0 until height) {
                        assertEquals("something touches the line at rows $top-$bottom (row $row)", 0.0, darkShare(row), 0.0)
                    }
                }
            }
        }
    }
}
