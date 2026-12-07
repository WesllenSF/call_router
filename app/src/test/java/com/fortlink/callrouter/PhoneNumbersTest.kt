package com.fortlink.callrouter

import com.fortlink.callrouter.util.PhoneNumbers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumbersTest {

    @Test fun clean() {
        assertEquals("+5511999990000", PhoneNumbers.clean(" +55 (11) 99999-0000 "))
        assertEquals("*123#", PhoneNumbers.clean("*123#"))
        assertEquals("5511", PhoneNumbers.clean("55+11"))
    }

    @Test fun sipUser() {
        assertEquals("011999990000", PhoneNumbers.toSipUser("+55 11 99999-0000"))
        assertEquals("11999990000", PhoneNumbers.toSipUser("+55 11 99999-0000", plus55Replacement = ""))
        assertEquals("02001", PhoneNumbers.toSipUser("2001", prefix = "0"))
    }

    @Test fun emergency() {
        assertTrue(PhoneNumbers.isEmergency("190"))
        assertTrue(PhoneNumbers.isEmergency(" 192 "))
        assertFalse(PhoneNumbers.isEmergency("1900"))
    }

    @Test fun sameNumber() {
        assertTrue(PhoneNumbers.sameNumber("+55 11 99999-0000", "(11) 99999-0000"))
        assertTrue(PhoneNumbers.sameNumber("011999990000", "99999-0000"))
        assertFalse(PhoneNumbers.sameNumber("2001", "12001"))
    }

    @Test fun t9() {
        assertTrue(PhoneNumbers.matchesT9("José Silva", "5673"))
        assertTrue(PhoneNumbers.matchesT9("José Silva", "74582"))
        assertTrue(PhoneNumbers.matchesT9("Ana Maria", "262"))
        assertFalse(PhoneNumbers.matchesT9("Ana", "1"))
        assertFalse(PhoneNumbers.matchesT9("Ana", ""))
    }

    @Test fun format() {
        assertEquals("(11) 99999-0000", PhoneNumbers.formatBr("11999990000"))
        assertEquals("(11) 3333-0000", PhoneNumbers.formatBr("1133330000"))
        assertEquals("+55 (11) 99999-0000", PhoneNumbers.formatBr("+5511999990000"))
        assertEquals("*99#", PhoneNumbers.formatBr("*99#"))
    }
}
