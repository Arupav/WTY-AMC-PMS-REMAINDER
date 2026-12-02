package com.example.pmsreminder.data

import org.apache.poi.ss.usermodel.Cell
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DataFormatter
import org.apache.poi.ss.usermodel.DateUtil
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import java.io.InputStream
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object ExcelParser {

    private val supportedDateFormats = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd"),
        DateTimeFormatter.ofPattern("dd/MM/yyyy"),
        DateTimeFormatter.ofPattern("dd-MM-yyyy"),
        DateTimeFormatter.ofPattern("MM/dd/yyyy"),
        DateTimeFormatter.ofPattern("d/M/yyyy"),
        DateTimeFormatter.ofPattern("d/M/yy"),
        DateTimeFormatter.ofPattern("MM-dd-yy"),
        DateTimeFormatter.ofPattern("M-d-yy")
    )

    private fun extractDate(cell: Cell, formatter: DataFormatter): LocalDate? {
        return when (cell.cellType) {
            CellType.NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell) || cell.numericCellValue > 20000) {
                    DateUtil.getJavaDate(cell.numericCellValue)
                        .toInstant()
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate()
                } else {
                    null
                }
            }
            CellType.FORMULA -> {
                when (cell.cachedFormulaResultType) {
                    CellType.NUMERIC -> {
                        val num = cell.numericCellValue
                        if (num > 20000) {
                            DateUtil.getJavaDate(num)
                                .toInstant()
                                .atZone(ZoneId.systemDefault())
                                .toLocalDate()
                        } else {
                            null
                        }
                    }
                    CellType.STRING -> parseDateText(cell.stringCellValue)
                    else -> {
                        val raw = formatter.formatCellValue(cell).trim()
                        parseDateText(raw)
                    }
                }
            }
            else -> {
                val raw = formatter.formatCellValue(cell).trim()
                parseDateText(raw)
            }
        }
    }

    private fun parseDateText(raw: String): LocalDate? {
        if (raw.isBlank()) return null
        return supportedDateFormats.firstNotNullOfOrNull { fmt ->
            runCatching { LocalDate.parse(raw, fmt) }.getOrNull()
        }
    }

    fun parse(inputStream: InputStream): List<PmsEntity> {
        val workbook = XSSFWorkbook(inputStream)
        val sheet = workbook.getSheetAt(0)
        val formatter = DataFormatter()
        val parsedItems = mutableListOf<PmsEntity>()

        var nextId = 1L
        var headerRowIndex = -1
        var snoCol = -1
        var dealerCol = -1
        var customerCol = -1
        var addressCol = -1
        val pmsCols = mutableListOf<Pair<Int, String>>()

        for (r in 0..sheet.lastRowNum) {
            val row = sheet.getRow(r) ?: continue
            var tempSno = -1
            var tempDealer = -1
            var tempCustomer = -1
            var tempAddress = -1
            val tempPms = mutableListOf<Pair<Int, String>>()

            for (c in 0 until row.lastCellNum) {
                val cellText = formatter.formatCellValue(row.getCell(c)).trim()
                when {
                    cellText.equals("S/no", ignoreCase = true) ||
                    cellText.equals("S.No", ignoreCase = true) -> tempSno = c
                    cellText.equals("Dealer Name", ignoreCase = true) -> tempDealer = c
                    cellText.equals("Customer Name", ignoreCase = true) -> tempCustomer = c
                    cellText.equals("Customer Address", ignoreCase = true) -> tempAddress = c
                    cellText.endsWith("PMS", ignoreCase = true) -> tempPms.add(c to cellText)
                }
            }

            if (tempDealer != -1 && tempCustomer != -1 && tempPms.isNotEmpty()) {
                headerRowIndex = r
                snoCol = tempSno
                dealerCol = tempDealer
                customerCol = tempCustomer
                addressCol = tempAddress
                pmsCols.addAll(tempPms)
                break
            }
        }

        if (headerRowIndex == -1) {
            workbook.close()
            return emptyList()
        }

        for (r in (headerRowIndex + 1)..sheet.lastRowNum) {
            val row = sheet.getRow(r) ?: continue
            val dealer = formatter.formatCellValue(row.getCell(dealerCol)).trim()
            val customer = formatter.formatCellValue(row.getCell(customerCol)).trim()
            if (dealer.isEmpty() || customer.isEmpty()) continue

            val sno = if (snoCol != -1) formatter.formatCellValue(row.getCell(snoCol)).trim() else ""
            val address = if (addressCol != -1) formatter.formatCellValue(row.getCell(addressCol)).trim() else ""

            for ((colIndex, pmsLabel) in pmsCols) {
                val cell = row.getCell(colIndex) ?: continue
                val pmsDate: LocalDate? = extractDate(cell, formatter)

                if (pmsDate != null) {
                    val reminderDate = pmsDate.minusDays(7)
                    parsedItems.add(
                        PmsEntity(
                            id = nextId++,
                            serialNo = sno,
                            dealerName = dealer,
                            customerName = customer,
                            customerAddress = address,
                            pmsLabel = pmsLabel,
                            pmsDateIso = pmsDate.toString(),
                            reminderDateIso = reminderDate.toString()
                        )
                    )
                }
            }
        }

        workbook.close()
        return parsedItems
    }
}
