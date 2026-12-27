package org.fuelstat.android.ui.transfer

/** Content of a report, independent of how it is drawn. */
data class ReportDocument(val title: String, val details: List<String>, val blocks: List<ReportBlock>)

sealed interface ReportBlock {
    data class Heading(val text: String) : ReportBlock
    data class Note(val text: String) : ReportBlock

    /** [footer] is the bold last row. Without [header] the table lists names and values. */
    data class Table(
        val columns: List<ReportColumn>,
        val rows: List<List<String>>,
        val header: Boolean = true,
        val footer: List<String>? = null,
    ) : ReportBlock
}

/** [weight] is the share of the page width. */
data class ReportColumn(val title: String, val weight: Float, val alignEnd: Boolean = false)
