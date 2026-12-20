package com.kmpgaraj.xprinter_label.printer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.createBitmap
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws a label to a bitmap sized exactly to the label in printer dots.
 *
 * Printing a bitmap (instead of TSPL text commands) keeps any script/font
 * working, e.g. Sinhala or Tamil, because Android does the text shaping.
 *
 * The expiry label is drawn here. The address label is drawn by Compose
 * (see `ShippingLabel`), which needs a window, so the screen renders it
 * and hands the finished bitmap over in [LabelContent.Address.rendered].
 */
object LabelBitmapRenderer {

    /** Xprinter label models are 203 dpi, which is 8 dots per millimetre. */
    const val DOTS_PER_MM = 8

    private const val MARGIN_DOTS = 8
    private const val BLOCK_GAP_DOTS = 6
    private const val MIN_SCALE = 0.4f
    private const val MIN_TEXT_DOTS = 8f

    /**
     * One run of text on a label. [size] is a fraction of the label height.
     * With [fitWidth] a single line that is too wide is shrunk to fit, instead of cut off.
     * Lines that share a [fitGroup] shrink by the same amount (the most any of them needs),
     * so they always stay the same size as each other.
     */
    private data class Block(
        val text: String,
        val size: Float,
        val bold: Boolean = false,
        val maxLines: Int = 1,
        val fitWidth: Boolean = false,
        val fitGroup: String? = null
    )

    /**
     * One printed row: the label repeated across [labelsInRow] columns, separated
     * by the job's column gap. Columns that are left out stay blank, which is how
     * a last row with fewer labels than columns is printed.
     */
    fun render(job: LabelJob, labelsInRow: Int = job.columns): Bitmap {
        val label = renderLabel(job)
        if (job.columns == 1) return label

        val row = createBitmap(job.rowWidthMm * DOTS_PER_MM, label.height)
        val canvas = Canvas(row)
        canvas.drawColor(Color.WHITE)
        val step = (job.widthMm + job.columnGapMm) * DOTS_PER_MM
        repeat(labelsInRow.coerceIn(0, job.columns)) { column ->
            canvas.drawBitmap(label, (column * step).toFloat(), 0f, null)
        }
        label.recycle()
        return row
    }

    /** A single label, sized exactly to the label in printer dots. */
    private fun renderLabel(job: LabelJob): Bitmap {
        val width = job.widthMm * DOTS_PER_MM
        val height = job.heightMm * DOTS_PER_MM

        return when (val content = job.content) {
            is LabelContent.Expiry -> {
                val bitmap = createBitmap(width, height)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                draw(
                    canvas,
                    expiryBlocks(content),
                    Rect(MARGIN_DOTS, MARGIN_DOTS, width - MARGIN_DOTS, height - MARGIN_DOTS),
                    reference = height,
                    centerVertically = true
                )
                bitmap
            }

            is LabelContent.Address -> {
                val label = checkNotNull(content.rendered) { "The address label has not been drawn yet." }
                check(label.width == width && label.height == height) {
                    "The address label is ${label.width}x${label.height} dots, not ${width}x$height."
                }
                // Copied, because a row of several labels recycles the bitmap it is given.
                label.copy(Bitmap.Config.ARGB_8888, false)
            }
        }
    }

    /**
     * One line per filled-in field, in label order: MRP, MFD, EXP, then the batch
     * number. The price and the two dates are the same size, and stay the same when
     * they shrink to fit the width; the batch number is a little smaller. Empty
     * fields get no line.
     */
    private fun expiryBlocks(content: LabelContent.Expiry): List<Block> {
        fun mainLine(caption: String, value: String) = value.nonBlankOrNull()?.let {
            Block("$caption: $it", 0.2f, bold = true, fitWidth = true, fitGroup = "main")
        }
        return listOfNotNull(
            mainLine("MRP", content.mrp),
            mainLine("MFD", formatLabelDate(content.mfd, content.monthYearOnly)),
            mainLine("EXP", formatLabelDate(content.exp, content.monthYearOnly)),
            content.batchNo.nonBlankOrNull()?.let { Block("Batch No: $it", 0.14f, fitWidth = true) }
        )
    }

    private fun String.nonBlankOrNull(): String? = trim().takeIf { it.isNotEmpty() }

    /**
     * Lays the blocks out top to bottom inside [area], either from the top or centred
     * vertically. If they do not fit, all text is scaled down together until they do.
     * Nothing is drawn outside [area].
     */
    private fun draw(
        canvas: Canvas,
        blocks: List<Block>,
        area: Rect,
        reference: Int,
        centerVertically: Boolean
    ) {
        val textWidth = area.width()
        val available = area.height()

        var scale = 1f
        var layouts = layoutBlocks(blocks, textWidth, reference, scale)
        while (totalHeight(layouts) > available && scale > MIN_SCALE) {
            scale -= 0.05f
            layouts = layoutBlocks(blocks, textWidth, reference, scale)
        }

        var top = if (centerVertically) {
            (area.top + (available - totalHeight(layouts)) / 2f).coerceAtLeast(area.top.toFloat())
        } else {
            area.top.toFloat()
        }
        canvas.save()
        canvas.clipRect(area)
        layouts.forEach { layout ->
            canvas.save()
            canvas.translate(area.left.toFloat(), top)
            layout.draw(canvas)
            canvas.restore()
            top += layout.height + BLOCK_GAP_DOTS
        }
        canvas.restore()
    }

    private fun totalHeight(layouts: List<StaticLayout>): Int =
        layouts.sumOf { it.height } + BLOCK_GAP_DOTS * (layouts.size - 1).coerceAtLeast(0)

    /**
     * Turns [blocks] into text layouts at the given [scale]. A [Block.fitWidth] line
     * that is too wide is shrunk to fit; lines of one [Block.fitGroup] all shrink by the
     * most that any of them needs, so they stay the same size.
     */
    private fun layoutBlocks(
        blocks: List<Block>,
        width: Int,
        reference: Int,
        scale: Float
    ): List<StaticLayout> {
        val paints = blocks.map { block ->
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = (reference * block.size * scale).roundToInt().coerceAtLeast(8).toFloat()
                typeface = if (block.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }
        // How much of its size each line can keep: 1 when it fits, less when it is too wide.
        val keep = blocks.mapIndexed { index, block ->
            if (block.fitWidth) min(1f, width / paints[index].measureText(block.text)) else 1f
        }
        val keepByGroup = blocks.indices
            .filter { blocks[it].fitGroup != null }
            .groupBy { blocks[it].fitGroup }
            .mapValues { (_, indices) -> indices.minOf { keep[it] } }

        return blocks.mapIndexed { index, block ->
            val paint = paints[index]
            val factor = block.fitGroup?.let { keepByGroup.getValue(it) } ?: keep[index]
            paint.textSize = (paint.textSize * factor).coerceAtLeast(MIN_TEXT_DOTS)
            StaticLayout.Builder.obtain(block.text, 0, block.text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(block.maxLines)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
        }
    }
}
