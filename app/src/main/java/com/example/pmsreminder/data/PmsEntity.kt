package com.example.pmsreminder.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class PmsEntity(
    val id: Long = 0,
    val serialNo: String,
    val contractType: String = "AMC", // "WTY" or "AMC"
    val dealerName: String,
    val customerName: String,
    val customerAddress: String,
    val pmsLabel: String,
    val pmsDateIso: String,
    val reminderDateIso: String
) {
    fun formattedForWhatsApp(): String {
        val displayDate = runCatching {
            LocalDate.parse(pmsDateIso).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
        }.getOrDefault(pmsDateIso)
        return "Customer Name: $customerName; PMS Details : $pmsLabel ; Due Date : $displayDate"
    }
}
