package com.xuannguyen.phonewarranty.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CsvTest {
    @Test fun quotesNewlinesAndBom() {
        val rows = parseCsv("﻿a,b,c\r\n\"x, y\",\"he said \"\"hi\"\"\",\"line1\nline2\"\n\n1,2,3")
        assertEquals(listOf(listOf("a", "b", "c"), listOf("x, y", "he said \"hi\"", "line1\nline2"), listOf("1", "2", "3")), rows)
    }

    @Test fun semicolonFromVietnameseExcel() = assertEquals(listOf(listOf("Serial", "Tên"), listOf("123", "Oppo")), parseCsv("Serial;Tên\n123;Oppo\n"))

    @Test fun headerMappingIgnoresAccentsAndOrder() {
        val cols = mapHeader(listOf("Tên sản phẩm", "IMEI 2", "Mã Serial", "Giá nhập (VNĐ)", "Giá bán (VNĐ)", "Bảo hành", "Ngày kích hoạt", "Khách hàng", "Số điện thoại"))
        assertEquals(2, cols[CsvField.SERIAL]); assertEquals(1, cols[CsvField.IMEI2]); assertEquals(0, cols[CsvField.NAME])
        assertEquals(3, cols[CsvField.IMPORT]); assertEquals(4, cols[CsvField.SALE]); assertEquals(5, cols[CsvField.DAYS])
        assertEquals(6, cols[CsvField.SOLD]); assertEquals(7, cols[CsvField.CUSTOMER]); assertEquals(8, cols[CsvField.PHONE])
    }

    @Test fun readsQrantyLikeExport() {
        val csv = """
            Serial,Tên máy,Giá nhập,Giá bán,Bảo hành,Ngày tạo,Ngày bán,Khách hàng,SĐT
            866024089231891,Oppo Find x9 ultra,"23.500.000","0",180 ngày,16/10/2026,,,
            860517088449675,One+ 15,15.550.000đ,16.200.000đ,6 tháng,2026-10-16,17/10/2026 09:12,Trần Mai,0987 654 321
            866024089231891,Bản trùng,1,1,1,,,,
            ,Không serial,1,1,1,,,,
        """.trimIndent()
        val r = readDevicesCsv(csv)
        assertEquals(2, r.devices.size)
        val (a, b) = r.devices
        assertEquals(23_500_000L, a.importPrice); assertEquals(0L, a.salePrice); assertEquals(180, a.warrantyDays)
        assertEquals(LocalDate.of(2026, 10, 16), a.createdOn); assertEquals(null, a.soldOn)
        assertEquals(180, b.warrantyDays); assertEquals(LocalDate.of(2026, 10, 17), b.soldOn); assertEquals("0987654321", b.phone)
        assertEquals(2, r.errors.size)
        assertTrue(r.errors[0].startsWith("Dòng 4"))
    }

    @Test fun missingSerialColumnIsReported() {
        val r = readDevicesCsv("Tên,Giá\nOppo,1")
        assertTrue(r.devices.isEmpty()); assertTrue(r.errors.single().contains("Serial"))
    }

    @Test fun exportRoundTrip() {
        val line = csvLine(listOf("70139/R5XN12206", "", "Redmi K90, bản 12/256", "6900000"))
        assertEquals("70139/R5XN12206,,\"Redmi K90, bản 12/256\",6900000", line)
        val back = readDevicesCsv(csvLine(EXPORT_HEADER) + "\n" + csvLine(listOf("70139/R5XN12206", "", "Redmi K90, bản 12/256", "6900000", "0", "90")))
        assertEquals("Redmi K90, bản 12/256", back.devices.single().name)
        assertEquals(90, back.devices.single().warrantyDays)
    }

    @Test fun daysAndDates() {
        assertEquals(365, parseDays("1 năm")); assertEquals(null, parseDays(""))
        assertEquals(LocalDate.of(2026, 1, 5), parseDay("5/1/2026")); assertEquals(null, parseDay("abc"))
    }
}
