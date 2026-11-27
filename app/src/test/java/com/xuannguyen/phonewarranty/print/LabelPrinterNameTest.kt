package com.xuannguyen.phonewarranty.print

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelPrinterNameTest {
    @Test fun shippingLabelPrinters() {
        listOf("N41BT-4BAB", "N43BT-0012", "XP-350B", "XP-420B", "TSC TE210", "Label Printer").forEach { assertTrue(it, LABEL_PRINTER_NAME.containsMatchIn(it)) }
    }

    @Test fun billPrintersStayOnEscPos() {
        listOf("XP-58IIH", "XP-80C", "MTP-II", "Printer001", "RPP02N").forEach { assertFalse(it, LABEL_PRINTER_NAME.containsMatchIn(it)) }
    }
}
