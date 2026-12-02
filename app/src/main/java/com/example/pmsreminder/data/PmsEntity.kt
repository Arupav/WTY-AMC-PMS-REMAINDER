package com.example.pmsreminder.data

import java.time.LocalDate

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
        val displayDate = LocalDate.parse(pmsDateIso).toString()
        return "Customer Name: $customerName; PMS Details : $pmsLabel ; Due Date : $displayDate"
    }
}
