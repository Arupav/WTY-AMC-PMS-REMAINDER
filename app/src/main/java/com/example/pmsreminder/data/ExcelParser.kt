package com.example.pmsreminder.data

import android.util.Xml
import org.apache.poi.ss.usermodel.Cell
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DataFormatter
import org.apache.poi.ss.usermodel.DateUtil
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream

object ExcelParser {

    private val supportedDateFormats = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd"),
        DateTimeFormatter.ofPattern("dd/MM/yyyy"),
        DateTimeFormatter.ofPattern("dd-MM-yyyy"),
        DateTimeFormatter.ofPattern("MM/dd/yyyy"),
        DateTimeFormatter.ofPattern("d/M/yyyy"),
        DateTimeFormatter.ofPattern("d/M/yy"),
        DateTimeFormatter.ofPattern("MM-dd-yy"),
        DateTimeFormatter.ofPattern("M-d-yy"),
        DateTimeFormatter.ofPattern("dd-MMM-yyyy"),
        DateTimeFormatter.ofPattern("d-MMM-yyyy")
    )

    private fun normalizeContractType(raw: String): String? {
        val clean = raw.trim().uppercase()
        return when {
            clean == "WTY" || clean.contains("WARRANTY") || clean.startsWith("WTY") -> "WTY"
            clean == "AMC" || clean.contains("CONTRACT") || clean.startsWith("AMC") -> "AMC"
            else -> null
        }
    }

    private fun maxPmsForContract(contractType: String): Int {
        return when (contractType.uppercase()) {
            "WTY" -> 3
            "AMC" -> 4
            else -> 4
        }
    }

    fun parse(inputStream: InputStream): List<PmsEntity> {
        val bytes = inputStream.readBytes()
        if (bytes.isEmpty()) return emptyList()

        val nativeResult = runCatching {
            parseXlsxNative(ByteArrayInputStream(bytes))
        }.getOrNull()

        if (!nativeResult.isNullOrEmpty()) {
            return nativeResult
        }

        return runCatching {
            configurePoiForAndroid()
            parseWithPoi(ByteArrayInputStream(bytes))
        }.getOrDefault(emptyList())
    }

    private fun configurePoiForAndroid() {
        System.setProperty("org.apache.poi.javax.xml.stream.XMLInputFactory", "com.sun.xml.internal.stream.XMLInputFactoryImpl")
        System.setProperty("org.apache.poi.javax.xml.stream.XMLOutputFactory", "com.sun.xml.internal.stream.XMLOutputFactoryImpl")
        System.setProperty("org.apache.poi.javax.xml.stream.XMLEventFactory", "com.sun.xml.internal.stream.events.XMLEventFactoryImpl")
        System.setProperty("log4j2.disableJmx", "true")
    }

    private fun parseXlsxNative(inputStream: InputStream): List<PmsEntity> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()

        val sheetEntryName = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sortedWith(compareBy({ it.length }, { it }))
            .firstOrNull() ?: return emptyList()

        val sheetBytes = entries[sheetEntryName] ?: return emptyList()
        val rows = parseSheetRows(sheetBytes, sharedStrings)
        if (rows.isEmpty()) return emptyList()

        var nextId = 1L
        var headerRowIndex = -1
        var snoCol = -1
        var typeCol = -1
        var dealerCol = -1
        var customerCol = -1
        var addressCol = -1
        val pmsCols = mutableListOf<Pair<Int, String>>()

        for (r in rows.indices) {
            val row = rows[r]
            var tempSno = -1
            var tempType = -1
            var tempDealer = -1
            var tempCustomer = -1
            var tempAddress = -1
            val tempPms = mutableListOf<Pair<Int, String>>()

            for ((colIdx, cellVal) in row) {
                val text = cellVal.displayText.trim()
                when {
                    text.equals("S/no", ignoreCase = true) ||
                    text.equals("S.No", ignoreCase = true) ||
                    text.equals("S No", ignoreCase = true) -> tempSno = colIdx
                    text.equals("WTY/AMC", ignoreCase = true) ||
                    text.equals("AMC/WTY", ignoreCase = true) ||
                    text.equals("Type", ignoreCase = true) ||
                    text.equals("Contract Type", ignoreCase = true) ||
                    text.equals("Service Type", ignoreCase = true) ||
                    text.equals("Category", ignoreCase = true) -> tempType = colIdx
                    text.equals("Dealer Name", ignoreCase = true) -> tempDealer = colIdx
                    text.equals("Customer Name", ignoreCase = true) -> tempCustomer = colIdx
                    text.equals("Customer Address", ignoreCase = true) -> tempAddress = colIdx
                    text.endsWith("PMS", ignoreCase = true) -> tempPms.add(colIdx to text)
                }
            }

            if (tempDealer != -1 && tempCustomer != -1 && tempPms.isNotEmpty()) {
                headerRowIndex = r
                snoCol = tempSno
                typeCol = tempType
                dealerCol = tempDealer
                customerCol = tempCustomer
                addressCol = tempAddress
                pmsCols.addAll(tempPms)
                break
            }
        }

        if (headerRowIndex == -1) return emptyList()

        // If no explicit header matched contract type, detect any column whose cells contain WTY or AMC
        if (typeCol == -1) {
            val candidateCounts = mutableMapOf<Int, Int>()
            for (r in (headerRowIndex + 1) until rows.size) {
                for ((colIdx, cellVal) in rows[r]) {
                    if (normalizeContractType(cellVal.displayText) != null) {
                        candidateCounts[colIdx] = (candidateCounts[colIdx] ?: 0) + 1
                    }
                }
            }
            typeCol = candidateCounts.maxByOrNull { it.value }?.key ?: -1
        }

        val parsedItems = mutableListOf<PmsEntity>()
        for (r in (headerRowIndex + 1) until rows.size) {
            val row = rows[r]
            val dealer = row[dealerCol]?.displayText?.trim().orEmpty()
            val customer = row[customerCol]?.displayText?.trim().orEmpty()
            if (dealer.isEmpty() || customer.isEmpty()) continue

            val sno = if (snoCol != -1) row[snoCol]?.displayText?.trim().orEmpty() else ""
            val address = if (addressCol != -1) row[addressCol]?.displayText?.trim().orEmpty() else ""
            val rowTypeRaw = if (typeCol != -1) row[typeCol]?.displayText?.trim().orEmpty() else ""
            val contractType = normalizeContractType(rowTypeRaw) ?: "AMC"
            val allowedPmsCols = pmsCols.take(maxPmsForContract(contractType))

            for ((colIndex, pmsLabel) in allowedPmsCols) {
                val rawCell = row[colIndex] ?: continue
                val pmsDate = parseRawCellDate(rawCell)
                if (pmsDate != null) {
                    val reminderDate = pmsDate.minusDays(7)
                    parsedItems.add(
                        PmsEntity(
                            id = nextId++,
                            serialNo = sno,
                            contractType = contractType,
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

        return parsedItems
    }

    private data class RawCell(
        val type: String,
        val rawValue: String,
        val displayText: String
    )

    private fun parseRawCellDate(cell: RawCell): LocalDate? {
        if (cell.type != "s" && cell.type != "str" && cell.type != "inlineStr") {
            val num = cell.rawValue.toDoubleOrNull()
            if (num != null && num > 20000.0) {
                return runCatching {
                    DateUtil.getJavaDate(num)
                        .toInstant()
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate()
                }.getOrNull()
            }
        }
        return parseDateText(cell.displayText.trim())
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSi = false
        var inT = false
        val currentText = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            inSi = true
                            currentText.clear()
                        }
                        "t" -> if (inSi) inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inT) {
                        currentText.append(parser.text)
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> inT = false
                        "si" -> {
                            list.add(currentText.toString())
                            inSi = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseSheetRows(xmlBytes: ByteArray, sharedStrings: List<String>): List<Map<Int, RawCell>> {
        val rows = mutableListOf<Map<Int, RawCell>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var currentRow: MutableMap<Int, RawCell>? = null
        var currentColIndex = -1
        var currentCellType = ""
        var inValueTag = false
        var inInlineTextTag = false
        val valueBuilder = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRow = mutableMapOf()
                        "c" -> {
                            val ref = parser.getAttributeValue(null, "r").orEmpty()
                            currentColIndex = columnRefToIndex(ref)
                            currentCellType = parser.getAttributeValue(null, "t").orEmpty()
                            valueBuilder.clear()
                        }
                        "v" -> inValueTag = true
                        "t" -> if (currentCellType == "inlineStr") inInlineTextTag = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inValueTag || inInlineTextTag) {
                        valueBuilder.append(parser.text)
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v" -> inValueTag = false
                        "t" -> inInlineTextTag = false
                        "c" -> {
                            val raw = valueBuilder.toString()
                            val display = if (currentCellType == "s") {
                                val idx = raw.trim().toIntOrNull()
                                if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                            } else {
                                raw
                            }
                            if (currentRow != null && currentColIndex >= 0 && display.isNotBlank()) {
                                currentRow[currentColIndex] = RawCell(currentCellType, raw.trim(), display)
                            }
                        }
                        "row" -> {
                            if (currentRow != null && currentRow.isNotEmpty()) {
                                rows.add(currentRow)
                            }
                            currentRow = null
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun columnRefToIndex(cellRef: String): Int {
        var col = 0
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return col - 1
    }

    private fun parseWithPoi(inputStream: InputStream): List<PmsEntity> {
        val workbook = XSSFWorkbook(inputStream)
        val sheet = workbook.getSheetAt(0)
        val formatter = DataFormatter()
        val parsedItems = mutableListOf<PmsEntity>()

        var nextId = 1L
        var headerRowIndex = -1
        var snoCol = -1
        var typeCol = -1
        var dealerCol = -1
        var customerCol = -1
        var addressCol = -1
        val pmsCols = mutableListOf<Pair<Int, String>>()

        for (r in 0..sheet.lastRowNum) {
            val row = sheet.getRow(r) ?: continue
            var tempSno = -1
            var tempType = -1
            var tempDealer = -1
            var tempCustomer = -1
            var tempAddress = -1
            val tempPms = mutableListOf<Pair<Int, String>>()

            val lastCol = row.lastCellNum.toInt()
            for (c in 0 until lastCol) {
                val cellText = formatter.formatCellValue(row.getCell(c)).trim()
                when {
                    cellText.equals("S/no", ignoreCase = true) ||
                    cellText.equals("S.No", ignoreCase = true) -> tempSno = c
                    cellText.equals("WTY/AMC", ignoreCase = true) ||
                    cellText.equals("AMC/WTY", ignoreCase = true) ||
                    cellText.equals("Type", ignoreCase = true) ||
                    cellText.equals("Contract Type", ignoreCase = true) ||
                    cellText.equals("Service Type", ignoreCase = true) -> tempType = c
                    cellText.equals("Dealer Name", ignoreCase = true) -> tempDealer = c
                    cellText.equals("Customer Name", ignoreCase = true) -> tempCustomer = c
                    cellText.equals("Customer Address", ignoreCase = true) -> tempAddress = c
                    cellText.endsWith("PMS", ignoreCase = true) -> tempPms.add(c to cellText)
                }
            }

            if (tempDealer != -1 && tempCustomer != -1 && tempPms.isNotEmpty()) {
                headerRowIndex = r
                snoCol = tempSno
                typeCol = tempType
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
            val rowTypeRaw = if (typeCol != -1) formatter.formatCellValue(row.getCell(typeCol)).trim() else ""
            val contractType = normalizeContractType(rowTypeRaw) ?: "AMC"
            val allowedPmsCols = pmsCols.take(maxPmsForContract(contractType))

            for ((colIndex, pmsLabel) in allowedPmsCols) {
                val cell = row.getCell(colIndex) ?: continue
                val pmsDate: LocalDate? = extractPoiDate(cell, formatter)

                if (pmsDate != null) {
                    val reminderDate = pmsDate.minusDays(7)
                    parsedItems.add(
                        PmsEntity(
                            id = nextId++,
                            serialNo = sno,
                            contractType = contractType,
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

    private fun extractPoiDate(cell: Cell, formatter: DataFormatter): LocalDate? {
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
                    else -> parseDateText(formatter.formatCellValue(cell).trim())
                }
            }
            else -> parseDateText(formatter.formatCellValue(cell).trim())
        }
    }

    private fun parseDateText(raw: String): LocalDate? {
        if (raw.isBlank()) return null
        return supportedDateFormats.firstNotNullOfOrNull { fmt ->
            runCatching { LocalDate.parse(raw, fmt) }.getOrNull()
        }
    }
}
