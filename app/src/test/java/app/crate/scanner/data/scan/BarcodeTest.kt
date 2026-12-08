package app.crate.scanner.data.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeTest {

    @Test fun stripsSpacesAndDashes() {
        val b = Barcode.normalize(" 5 099902-987729 ")!!
        assertEquals("5099902987729", b.code)
        assertEquals(Symbology.EAN13, b.symbology)
        assertTrue(b.checkDigitOk)
    }

    @Test fun upcAAndEan13WithLeadingZeroAreTheSameRecord() {
        val upc = Barcode.normalize("077774600125")!!
        val ean = Barcode.normalize("0077774600125")!!
        assertEquals(upc.code, ean.code)
        assertEquals("0077774600125", upc.code)
        assertEquals(Symbology.UPCA, upc.symbology)
        assertTrue(upc.checkDigitOk)
    }

    @Test fun rejectsWrongLengths() {
        assertNull(Barcode.normalize(""))
        assertNull(Barcode.normalize("12345"))
        assertNull(Barcode.normalize("12345678901234"))
        assertNull(Barcode.normalize("abc-def"))
    }

    @Test fun checkDigit() {
        assertTrue(Barcode.checkOk("4006381333931"))   // EAN-13
        assertFalse(Barcode.checkOk("4006381333932"))
        assertTrue(Barcode.checkOk("96385074"))        // EAN-8
        assertTrue(Barcode.checkOk("036000291452"))    // UPC-A
    }

    @Test fun expandsUpcE() {
        assertEquals("042100005264", Barcode.expandUpcE("04252614"))  // last digit 2 rule
        assertEquals("012300000454", Barcode.expandUpcE("01234534"))  // 3 rule
        assertEquals("012340000054", Barcode.expandUpcE("01234544"))  // 4 rule
        assertEquals("012345000058", Barcode.expandUpcE("01234558"))  // 5-9 rule
        assertNull(Barcode.expandUpcE("21234558"))                   // number system 2 isn't UPC-E
    }

    @Test fun eightDigitsFollowTheCameraHint() {
        val e = Barcode.normalize("04252614", Symbology.UPCE)!!
        assertEquals(Symbology.UPCE, e.symbology)
        assertEquals("0042100005264", e.code)
        assertTrue(e.checkDigitOk)
        val ean8 = Barcode.normalize("96385074")!!
        assertEquals(Symbology.EAN8, ean8.symbology)
        assertEquals("96385074", ean8.code)
    }

    @Test fun typedUpcEIsRecognisedByItsCheckDigit() {
        val e = Barcode.normalize("04252614")!!
        assertEquals(Symbology.UPCE, e.symbology)
    }

    @Test fun searchVariantsCoverBothUpcForms() {
        val v = Barcode.searchVariants(Barcode.normalize("077774600125")!!)
        assertEquals(listOf("077774600125", "0077774600125"), v)
        val e = Barcode.searchVariants(Barcode.normalize("0077774600125")!!)
        assertEquals(listOf("0077774600125", "077774600125"), e)
    }

    @Test fun gateIgnoresRepeatsWithinWindowAndKeepsAHeldSleeveQuiet() {
        var now = 0L
        val gate = ScanGate(windowMs = 4_000) { now }
        assertFalse(gate.isRepeat("a"))
        now = 1_000; assertTrue(gate.isRepeat("a"))
        now = 4_500; assertTrue(gate.isRepeat("a"))   // still in view: timer was refreshed at 1 000
        now = 9_000; assertFalse(gate.isRepeat("a"))  // taken away and shown again
        assertFalse(gate.isRepeat("b"))
    }
}
