package com.example.pmsreminder.data

import android.util.Xml
import org.apache.poi.ss.usermodel.DateUtil
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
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

    private val zoneId: ZoneId by lazy { ZoneId.systemDefault() }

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
        var sharedStringsBytes: ByteArray? = null
        var firstSheetBytes: ByteArray? = null
        var firstSheetName: String? = null

        ZipInputStream(BufferedInputStream(inputStream, 65536)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name
                    if (name == "xl/sharedStrings.xml") {
                        sharedStringsBytes = zis.readBytes()
                    } else if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                        if (firstSheetName == null ||
                            name.length < firstSheetName!!.length ||
                            (name.length == firstSheetName!!.length && name < firstSheetName!!)
                        ) {
                            firstSheetName = name
                            firstSheetBytes = zis.readBytes()
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sheetBytes = firstSheetBytes ?: return emptyList()
        val sharedStrings = sharedStringsBytes?.let { parseSharedStrings(it) } ?: emptyList()

        val rows = parseSheetRows(sheetBytes, sharedStrings)
        if (rows.isEmpty()) return emptyList()

        var nextId = 1L
        var headerRowIndex = -1
        var snoCol = -1
        var typeCol = -1
        var dealerCol = -1
        var customerCol = -1
        var addressCol = -1
        val pmsCols = ArrayList<Pair<Int, String>>(6)

        for (r in rows.indices) {
            val row = rows[r]
            var tempSno = -1
            var tempType = -1
            var tempDealer = -1
            var tempCustomer = -1
            var tempAddress = -1
            val tempPms = ArrayList<Pair<Int, String>>(6)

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

        if (typeCol == -1) {
            val candidateCounts = HashMap<Int, Int>()
            for (r in (headerRowIndex + 1) until rows.size) {
                for ((colIdx, cellVal) in rows[r]) {
                    if (normalizeContractType(cellVal.displayText) != null) {
                        candidateCounts[colIdx] = (candidateCounts[colIdx] ?: 0) + 1
                    }
                }
            }
            typeCol = candidateCounts.maxByOrNull { it.value }?.key ?: -1
        }

        val parsedItems = ArrayList<PmsEntity>(rows.size * 2)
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
                        .atZone(zoneId)
                        .toLocalDate()
                }.getOrNull()
            }
        }
        return parseDateText(cell.displayText.trim())
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = ArrayList<String>(256)
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSi = false
        var inT = false
        val currentText = StringBuilder(64)

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            inSi = true
                            currentText.setLength(0)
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
        val rows = ArrayList<Map<Int, RawCell>>(256)
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var currentRow: MutableMap<Int, RawCell>? = null
        var currentColIndex = -1
        var currentCellType = ""
        var inValueTag = false
        var inInlineTextTag = false
        val valueBuilder = StringBuilder(32)

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRow = HashMap(12)
                        "c" -> {
                            val ref = parser.getAttributeValue(null, "r").orEmpty()
                            currentColIndex = columnRefToIndex(ref)
                            currentCellType = parser.getAttributeValue(null, "t").orEmpty()
                            valueBuilder.setLength(0)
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
        for (i in 0 until cellRef.length) {
            val ch = cellRef[i]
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

    private fun parseDateText(raw: String): LocalDate? {
        if (raw.isBlank()) return null
        for (fmt in supportedDateFormats) {
            val parsed = runCatching { LocalDate.parse(raw, fmt) }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }
}
