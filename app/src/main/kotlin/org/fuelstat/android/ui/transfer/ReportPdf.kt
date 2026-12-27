package org.fuelstat.android.ui.transfer

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.io.OutputStream

/** Where the pages go: into a PDF, into bitmaps in tests, or nowhere while the pages are counted. */
interface ReportPages {
    fun start(number: Int): Canvas?
    fun finish()
}

/**
 * Lays a [ReportDocument] out on A4 pages, in points (1/72 inch). Always black on white, whatever the app's theme.
 * Tables repeat their header after a page break and never split a row.
 *
 * @param pageLabel text for "page of pages"
 */
class ReportPdf(private val document: ReportDocument, private val brand: String, private val pageLabel: (Int, Int) -> String) {

    fun write(out: OutputStream) {
        val total = draw(NoPages, 0)
        val pdf = PdfDocument()
        try {
            draw(
                object : ReportPages {
                    private lateinit var page: PdfDocument.Page
                    override fun start(number: Int): Canvas {
                        page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, number).create())
                        return page.canvas
                    }

                    override fun finish() = pdf.finishPage(page)
                },
                total,
            )
            pdf.writeTo(out)
        } finally {
            pdf.close()
        }
    }

    /** Returns the number of pages; [total] is only printed. */
    fun draw(pages: ReportPages, total: Int): Int = Run(pages, total).run()

    private object NoPages : ReportPages {
        override fun start(number: Int): Canvas? = null
        override fun finish() = Unit
    }

    private inner class Run(private val pages: ReportPages, private val total: Int) {
        private var number = 0
        private var y = 0f
        private var canvas: Canvas? = null

        fun run(): Int {
            startPage()
            text(document.title, TITLE)
            document.details.forEach { text(it, DETAIL) }
            y += 6f
            document.blocks.forEachIndexed { index, block ->
                when (block) {
                    is ReportBlock.Heading -> {
                        y += 14f
                        // A heading alone at the bottom belongs to the next page
                        ensure(layout(block.text, HEADING, WIDTH).height + 4f + startHeight(document.blocks.getOrNull(index + 1)))
                        text(block.text, HEADING)
                        y += 4f
                    }
                    is ReportBlock.Note -> {
                        y += 4f
                        ensure(layout(block.text, DETAIL, WIDTH).height.toFloat())
                        text(block.text, DETAIL)
                    }
                    is ReportBlock.Table -> table(block)
                }
            }
            finishPage()
            return number
        }

        private fun startPage() {
            number++
            canvas = pages.start(number)
            y = MARGIN
        }

        private fun finishPage() {
            canvas?.let { canvas ->
                val base = PAGE_HEIGHT - MARGIN + 18f
                canvas.drawLine(MARGIN, base - 12f, MARGIN + WIDTH, base - 12f, RULE)
                canvas.drawText(brand, MARGIN, base, FOOTER)
                val label = pageLabel(number, total)
                canvas.drawText(label, MARGIN + WIDTH - FOOTER.measureText(label), base, FOOTER)
            }
            pages.finish()
        }

        /** Starts a new page unless [height] still fits. */
        private fun ensure(height: Float): Boolean {
            if (y + height <= BOTTOM) return false
            finishPage()
            startPage()
            return true
        }

        private fun text(text: String, paint: TextPaint) {
            val layout = layout(text, paint, WIDTH)
            draw(layout, MARGIN, y)
            y += layout.height
        }

        private fun draw(layout: StaticLayout, x: Float, top: Float) {
            val canvas = canvas ?: return
            canvas.save()
            canvas.translate(x, top)
            layout.draw(canvas)
            canvas.restore()
        }

        private fun startHeight(block: ReportBlock?): Float = when (block) {
            is ReportBlock.Table -> {
                val header = if (block.header) height(cells(block, block.columns.map { it.title }, CELL_BOLD)) else 0f
                header + (block.rows.firstOrNull()?.let { height(cells(block, it, CELL)) } ?: 0f)
            }
            is ReportBlock.Note -> layout(block.text, DETAIL, WIDTH).height + 4f
            else -> 0f
        }

        private fun table(table: ReportBlock.Table) {
            val header = if (table.header) cells(table, table.columns.map { it.title }, CELL_BOLD) else null
            header?.let { row(table, it, HEADER_FILL) }
            table.rows.forEachIndexed { index, values ->
                val cells = cells(table, values, CELL)
                // The footer must not stand alone on the next page
                val footer = table.footer?.takeIf { index == table.rows.lastIndex }?.let { height(cells(table, it, CELL_BOLD)) } ?: 0f
                if (ensure(height(cells) + footer)) header?.let { row(table, it, HEADER_FILL) }
                row(table, cells, null)
            }
            table.footer?.let { row(table, cells(table, it, CELL_BOLD), null) }
        }

        private fun row(table: ReportBlock.Table, cells: List<StaticLayout>, fill: Paint?) {
            val height = height(cells)
            fill?.let { canvas?.drawRect(MARGIN, y, MARGIN + WIDTH, y + height, it) }
            var x = MARGIN
            cells.forEachIndexed { index, cell ->
                draw(cell, x + PAD, y + PAD)
                x += width(table, index)
            }
            y += height
            canvas?.drawLine(MARGIN, y, MARGIN + WIDTH, y, RULE)
        }

        private fun height(cells: List<StaticLayout>): Float = (cells.maxOfOrNull { it.height } ?: 0) + 2 * PAD

        private fun width(table: ReportBlock.Table, index: Int): Float =
            WIDTH * table.columns[index].weight / table.columns.sumOf { it.weight.toDouble() }.toFloat()

        private fun cells(table: ReportBlock.Table, values: List<String>, paint: TextPaint): List<StaticLayout> =
            table.columns.mapIndexed { index, column ->
                layout(
                    values.getOrElse(index) { "" }, paint, width(table, index) - 2 * PAD,
                    if (column.alignEnd) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL,
                )
            }
    }

    companion object {
        /** A4 */
        const val PAGE_WIDTH = 595
        const val PAGE_HEIGHT = 842
        private const val MARGIN = 42f
        private const val WIDTH = PAGE_WIDTH - 2 * MARGIN
        private const val BOTTOM = PAGE_HEIGHT - MARGIN - 6f
        private const val PAD = 3f

        /** A single endless note must not become a row that fits on no page. */
        private const val MAX_LINES = 12

        private fun paint(size: Float, bold: Boolean = false, color: Int = Color.BLACK) =
            TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                textSize = size
                this.color = color
                typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
                fontFeatureSettings = "tnum"
            }

        private val GREY = Color.rgb(0x4B, 0x55, 0x63)
        private val TITLE = paint(20f, bold = true)
        private val HEADING = paint(13f, bold = true)
        private val DETAIL = paint(9.5f, color = GREY)
        private val CELL = paint(8.5f)
        private val CELL_BOLD = paint(8.5f, bold = true)
        private val FOOTER = paint(8f, color = GREY)
        private val HEADER_FILL = Paint().apply { color = Color.rgb(0xEE, 0xF1, 0xF5) }
        private val RULE = Paint().apply {
            color = Color.rgb(0xD0, 0xD5, 0xDD)
            strokeWidth = 0.5f
        }

        private fun layout(
            text: String,
            paint: TextPaint,
            width: Float,
            alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        ): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt())
            .setAlignment(alignment)
            .setMaxLines(MAX_LINES)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .build()
    }
}
