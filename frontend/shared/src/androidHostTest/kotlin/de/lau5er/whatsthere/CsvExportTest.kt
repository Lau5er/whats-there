package de.lau5er.whatsthere

import de.lau5er.whatsthere.data.CsvExport
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvExportTest {
    @Test
    fun quotesOnlyWhatNeedsQuoting() {
        assertEquals("Milk", CsvExport.escape("Milk"))
        assertEquals("\"Milk, 3.5%\"", CsvExport.escape("Milk, 3.5%"))
        assertEquals("\"the \"\"good\"\" one\"", CsvExport.escape("the \"good\" one"))
        assertEquals("\"two\nlines\"", CsvExport.escape("two\nlines"))
    }

    @Test
    fun cellsThatLookLikeFormulasStayText() {
        assertEquals("'=HYPERLINK(\"http://x\")".let { "\"" + it.replace("\"", "\"\"") + "\"" }, CsvExport.escape("=HYPERLINK(\"http://x\")"))
        assertEquals("'+1", CsvExport.escape("+1"))
        assertEquals("'@SUM(A1)", CsvExport.escape("@SUM(A1)"))
        assertEquals("Milch", CsvExport.escape("Milch"))
    }
}
