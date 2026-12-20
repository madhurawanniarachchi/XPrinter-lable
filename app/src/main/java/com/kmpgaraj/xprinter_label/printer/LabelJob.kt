package com.kmpgaraj.xprinter_label.printer

import android.graphics.Bitmap

/** The kinds of label the app can print. */
enum class LabelType(val displayName: String) {
    EXPIRY("Expiry date"),
    ADDRESS("Address");

    /** The size picked when nothing suitable has been chosen yet. Always one of [LabelSize.standard]. */
    val defaultSize: LabelSize
        get() = when (this) {
            EXPIRY -> LabelSize.default
            ADDRESS -> LabelSize(100, 150) // the common 4 x 6 in shipping label
        }

    /** The smallest size this type needs (width × height), for display, or null when any size will do. */
    val minimumSizeText: String?
        get() = when (this) {
            EXPIRY -> null
            ADDRESS -> "9 × 13.5 cm, upright"
        }

    /**
     * Whether this type of label can be read at [size]. The address label is a 4 x 6 in
     * (10 x 15 cm) upright courier form with about two dozen lines, drawn at that size and
     * scaled down to fit a smaller label. Below 9 x 13.5 cm the text gets too small to
     * read, and a label that is wider than tall leaves most of the space unused.
     * Any size suits an expiry label.
     */
    fun allows(size: LabelSize): Boolean = when (this) {
        EXPIRY -> true
        ADDRESS -> size.widthMm >= ADDRESS_MIN_WIDTH_MM && size.heightMm >= ADDRESS_MIN_HEIGHT_MM
    }

    private companion object {
        const val ADDRESS_MIN_WIDTH_MM = 90
        const val ADDRESS_MIN_HEIGHT_MM = 135
    }
}

/**
 * A date picked as dd/MM/yyyy, as it is printed: unchanged, or as MM/yyyy when
 * [monthYearOnly]. Text that is not in that form (for example a placeholder) is
 * left as it is.
 */
fun formatLabelDate(date: String, monthYearOnly: Boolean): String {
    val text = date.trim()
    if (!monthYearOnly) return text
    val parts = text.split('/')
    return if (parts.size == 3) "${parts[1]}/${parts[2]}" else text
}

/** What is written on a label. One subtype per [LabelType]. */
sealed interface LabelContent {

    /**
     * Product label with price, manufacture date, expiry date and batch number.
     * Every field is optional; an empty one is left off the printed label.
     * The dates are held as picked (dd/MM/yyyy); with [monthYearOnly] they are
     * printed as MM/yyyy, leaving the day off.
     */
    data class Expiry(
        val mrp: String = "",
        val mfd: String = "",
        val exp: String = "",
        val batchNo: String = "",
        val monthYearOnly: Boolean = false
    ) : LabelContent {
        val isEmpty: Boolean get() = listOf(mrp, mfd, exp, batchNo).all { it.isBlank() }
    }

    /**
     * A courier shipping label (4 x 6 in): the courier's details, the [sender] with a [logo],
     * the [receiver], the [parcel], cash on delivery and a proof-of-delivery block with a box
     * for the courier's sticker.
     *
     * Every field is optional. An empty one stays blank on the label, so it can be written by hand.
     *
     * The label is drawn by Compose, which needs a window, so the screen renders it and puts
     * the result in [rendered] just before the job is printed; see `renderShippingLabelBitmap`.
     */
    data class Address(
        val sender: Sender,
        val receiver: Receiver,
        val parcel: Parcel,
        val logo: Bitmap? = null,
        /** The finished label, exactly the size of the label in printer dots. Set when it is time to print. */
        val rendered: Bitmap? = null
    ) : LabelContent
}

/** Who sends the parcel: the name and contact number printed next to the logo. */
data class Sender(
    val name: String = DEFAULT_NAME,
    val contact: String = ""
) {
    /** True when there is nothing to clear: no contact number, and the name is still the default. */
    val isEmpty: Boolean get() = contact.isBlank() && name == DEFAULT_NAME

    companion object {
        /** The sender's name until it is changed. */
        const val DEFAULT_NAME = "SCENTEDSAIL PVT"
    }
}

/** Who gets the parcel and where to find them. */
data class Receiver(
    val name: String = "",
    /** Street, number, flat; may span several lines. */
    val address: String = "",
    val phone1: String = "",
    val phone2: String = "",
    val district: String = "",
    val nearestCity: String = ""
)

/** The parcel itself and how it is paid for. Free text, so units and currency are up to the user. */
data class Parcel(
    /** dd/MM/yyyy. */
    val issuedDate: String = "",
    val orderNo: String = "",
    val description: String = "",
    /** With its unit, for example "1 kg". */
    val weight: String = "",
    /** Cash on delivery: the amount the courier collects. The label prints "Rs." in front of it. */
    val codAmount: String = ""
)

/**
 * Everything needed to print one label design.
 *
 * [widthMm] x [heightMm] is a single label. On a roll with several labels side
 * by side, [columns] and [columnGapMm] describe the layout, and [copies] is the
 * total number of labels wanted (they are spread across the columns).
 */
data class LabelJob(
    val content: LabelContent,
    val widthMm: Int,
    val heightMm: Int,
    val copies: Int = 1,
    val gapMm: Double = DEFAULT_GAP_MM,
    val columns: Int = 1,
    val columnGapMm: Int = DEFAULT_COLUMN_GAP_MM
) {
    init {
        require(widthMm > 0 && heightMm > 0) { "Label size must be positive" }
        require(copies > 0) { "Copies must be at least 1" }
        require(columns in 1..MAX_COLUMNS) { "Columns must be between 1 and $MAX_COLUMNS" }
        require(columnGapMm >= 0) { "Column gap cannot be negative" }
    }

    /** Width of one printed row: every column plus the gaps between them. */
    val rowWidthMm: Int get() = columns * widthMm + (columns - 1) * columnGapMm

    /** Rows the roll advances. The last one may hold fewer labels than [columns]. */
    val rows: Int get() = (copies + columns - 1) / columns

    /** How many labels are printed in the last row (1..[columns]). */
    val lastRowLabels: Int get() = copies - (rows - 1) * columns

    companion object {
        const val DEFAULT_GAP_MM = 2.0
        const val DEFAULT_COLUMN_GAP_MM = 2
        const val MAX_COLUMNS = 6
        const val MAX_COLUMN_GAP_MM = 50
    }
}

/** A USB device that can be selected as the label printer. */
data class UsbPrinterInfo(
    /** Stable-ish id: "productId-vendorId". */
    val id: String,
    val name: String
)
