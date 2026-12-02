package com.example.pmsreminder.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object PmsStorage {
    private val _schedules = MutableStateFlow<List<PmsEntity>>(emptyList())
    val schedules: StateFlow<List<PmsEntity>> = _schedules.asStateFlow()

    private fun file(context: Context): File = File(context.filesDir, "pms_schedules.json")

    fun load(context: Context): List<PmsEntity> {
        val f = file(context)
        if (!f.exists()) {
            _schedules.value = emptyList()
            return emptyList()
        }
        val arr = JSONArray(f.readText())
        val list = mutableListOf<PmsEntity>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val rawType = o.optString("contractType", "AMC").trim().uppercase()
            val normalizedType = if (rawType.contains("WTY") || rawType.contains("WARRANTY")) "WTY" else "AMC"
            list.add(
                PmsEntity(
                    id = o.optLong("id", i.toLong() + 1),
                    serialNo = o.optString("serialNo", ""),
                    contractType = normalizedType,
                    dealerName = o.optString("dealerName", ""),
                    customerName = o.optString("customerName", ""),
                    customerAddress = o.optString("customerAddress", ""),
                    pmsLabel = o.optString("pmsLabel", ""),
                    pmsDateIso = o.optString("pmsDateIso", ""),
                    reminderDateIso = o.optString("reminderDateIso", "")
                )
            )
        }
        _schedules.value = list
        return list
    }

    fun saveAll(context: Context, items: List<PmsEntity>) {
        val arr = JSONArray()
        items.forEachIndexed { index, item ->
            arr.put(
                JSONObject().apply {
                    put("id", index + 1L)
                    put("serialNo", item.serialNo)
                    put("contractType", item.contractType)
                    put("dealerName", item.dealerName)
                    put("customerName", item.customerName)
                    put("customerAddress", item.customerAddress)
                    put("pmsLabel", item.pmsLabel)
                    put("pmsDateIso", item.pmsDateIso)
                    put("reminderDateIso", item.reminderDateIso)
                }
            )
        }
        file(context).writeText(arr.toString())
        _schedules.value = items
    }

    fun getByReminderDate(context: Context, targetDateIso: String): List<PmsEntity> {
        val current = if (_schedules.value.isEmpty()) load(context) else _schedules.value
        return current.filter { it.reminderDateIso == targetDateIso }
    }
}
