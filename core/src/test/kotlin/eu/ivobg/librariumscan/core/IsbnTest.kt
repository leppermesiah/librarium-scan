package eu.ivobg.librariumscan.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IsbnTest {
    @Test fun validates13() {
        assertTrue(Isbn.isValid13("9780306406157"))
        assertFalse(Isbn.isValid13("9780306406158"))
    }

    @Test fun convertsIsbn10WithHyphens() {
        assertEquals("9780306406157", Isbn.toIsbn13("0-306-40615-2"))
    }

    @Test fun handlesXCheckDigit() {
        assertTrue(Isbn.isValid10("080442957X"))
        assertEquals("9780804429573", Isbn.toIsbn13("080442957x"))
    }

    @Test fun rejectsNonBookEan() {
        // valid EAN-13 but not a 978/979 book barcode
        assertNull(Isbn.toIsbn13("4006381333931"))
    }

    @Test fun rejectsGarbage() {
        assertNull(Isbn.toIsbn13("12345"))
        assertNull(Isbn.toIsbn13(""))
    }

    @Test fun keepsValid13WithSpaces() {
        assertEquals("9780306406157", Isbn.toIsbn13(" 978 0 306 40615 7 "))
    }
}
