package com.example.pmsreminder.ui

import android.app.DatePickerDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.pmsreminder.data.PmsEntity
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PmsScreen(
    allSchedules: List<PmsEntity>,
    notificationMessage: String?,
    onUploadExcelClick: () -> Unit,
    onTestNotificationClick: () -> Unit
) {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }

    // Safe date helper so malformed dates never crash UI
    fun parseDateSafe(iso: String): LocalDate? =
        runCatching { LocalDate.parse(iso) }.getOrNull()

    // 1. Next 7 days schedules
    val upcoming7Days = remember(allSchedules, today) {
        allSchedules.filter { item ->
            val pmsDate = parseDateSafe(item.pmsDateIso)
            pmsDate != null && !pmsDate.isBefore(today) && !pmsDate.isAfter(today.plusDays(7))
        }
    }

    // Track checked state for Next 7 Days items (default all checked)
    val selected7DayIds = remember { mutableStateMapOf<Long, Boolean>() }
    LaunchedEffect(upcoming7Days) {
        upcoming7Days.forEach { item ->
            if (item.id !in selected7DayIds) {
                selected7DayIds[item.id] = true
            }
        }
    }

    // Track expanded dealer groups in Ready to Share
    val expandedDealers = remember { mutableStateMapOf<String, Boolean>() }

    // Group Next 7 Days by Dealer Name
    val grouped7Days = remember(upcoming7Days) {
        upcoming7Days.groupBy { it.dealerName.ifBlank { "UNKNOWN DEALER" } }
    }

    // 2. Simultaneous Filter States ("PMS SCHEDULE BY DATE" and "PMS SCHEDULE BY DEALER")
    var dateFilterEnabled by remember { mutableStateOf(false) }
    var dealerFilterEnabled by remember { mutableStateOf(false) }

    // Date range state
    var startDate by remember { mutableStateOf(today) }
    var endDate by remember { mutableStateOf(today.plusDays(30)) }

    // Dealer filter state using an immutable Set snapshot to avoid map mutation crashes
    val allDealers = remember(allSchedules) {
        allSchedules
            .map { it.dealerName.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    }
    var selectedDealers by remember(allDealers) { mutableStateOf(emptySet<String>()) }

    // Applied combined filter snapshot (updated when pressing CHECK)
    var appliedResults by remember(allSchedules) { mutableStateOf(allSchedules) }
    var hasAppliedFilter by remember(allSchedules) { mutableStateOf(false) }

    // Checked items in All / Filtered PMS Schedules for WhatsApp sharing
    val selectedAllScheduleIds = remember { mutableStateMapOf<Long, Boolean>() }

    val displayedList = remember(
        allSchedules,
        dateFilterEnabled,
        dealerFilterEnabled,
        hasAppliedFilter,
        appliedResults
    ) {
        when {
            !dateFilterEnabled && !dealerFilterEnabled -> allSchedules
            hasAppliedFilter -> appliedResults
            else -> emptyList()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("WTY/AMC PMS Reminder") })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onUploadExcelClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Upload Excel (.xlsx)")
                }
                OutlinedButton(
                    onClick = onTestNotificationClick
                ) {
                    Text("Check Now")
                }
            }

            // Ready to Share (7-Day PMS Alert) grouped by Dealer with "+" expand & checkboxes
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Ready to Share (7-Day PMS Alert)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    if (grouped7Days.isEmpty()) {
                        Text(
                            text = if (!notificationMessage.isNullOrBlank()) notificationMessage
                            else "No PMS due within the next 7 days.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        grouped7Days.forEach { (dealerName, items) ->
                            val isExpanded = expandedDealers[dealerName] == true
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                expandedDealers[dealerName] = !isExpanded
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.Add,
                                            contentDescription = if (isExpanded) "Collapse" else "Expand",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "$dealerName (${items.size})",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    if (isExpanded) {
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                        items.forEach { item ->
                                            val checked = selected7DayIds[item.id] ?: true
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        selected7DayIds[item.id] = !checked
                                                    }
                                                    .padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = checked,
                                                    onCheckedChange = { selected7DayIds[item.id] = it }
                                                )
                                                Text(
                                                    text = "${item.customerName} : ${item.pmsLabel} : ${item.pmsDateIso}",
                                                    style = MaterialTheme.typography.bodyMedium
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val checked7DayItems = upcoming7Days.filter { selected7DayIds[it.id] == true }
                        val share7DayText = formatWhatsAppShareList(checked7DayItems)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (share7DayText.isBlank()) {
                                        Toast.makeText(context, "Select at least one schedule to share", Toast.LENGTH_SHORT).show()
                                    } else {
                                        shareToWhatsApp(context, share7DayText)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share Selected (${checked7DayItems.size})")
                            }
                            OutlinedButton(
                                onClick = {
                                    if (share7DayText.isNotBlank()) {
                                        copyToClipboard(context, share7DayText)
                                    }
                                }
                            ) {
                                Text("Copy")
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // All Uploaded Schedules with Simultaneous Filters in UPPER CASE
            Text(
                text = "All Uploaded Schedules (${allSchedules.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            // Filter Mode Selector Chips (Both can be active at the same time; names in UPPER CASE)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = dateFilterEnabled,
                    onClick = {
                        dateFilterEnabled = !dateFilterEnabled
                        hasAppliedFilter = false
                    },
                    label = { Text("PMS SCHEDULE BY DATE") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.DateRange,
                            contentDescription = "PMS SCHEDULE BY DATE",
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )

                FilterChip(
                    selected = dealerFilterEnabled,
                    onClick = {
                        dealerFilterEnabled = !dealerFilterEnabled
                        hasAppliedFilter = false
                    },
                    label = { Text("PMS SCHEDULE BY DEALER") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.List,
                            contentDescription = "PMS SCHEDULE BY DEALER",
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // Combined Filter Panel when either or both filters are active
            if (dateFilterEnabled || dealerFilterEnabled) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (dateFilterEnabled) {
                            Text(
                                text = "SELECT DATE RANGE",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )

                            // Symmetric Capsule Boundary Controls with FROM and TO directly above each date
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "FROM",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .clickable {
                                                showDatePicker(context, startDate) { picked ->
                                                    startDate = picked
                                                }
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = startDate.toString(),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "TO",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .clickable {
                                                showDatePicker(context, endDate) { picked ->
                                                    endDate = picked
                                                }
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = endDate.toString(),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (dateFilterEnabled && dealerFilterEnabled) {
                            HorizontalDivider()
                        }

                        if (dealerFilterEnabled) {
                            Text(
                                text = "SELECT DEALER(S)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (allDealers.isEmpty()) {
                                Text("No dealers uploaded yet.", style = MaterialTheme.typography.bodySmall)
                            } else {
                                allDealers.forEach { dealer ->
                                    val isChecked = dealer in selectedDealers
                                    val toggleDealer = {
                                        selectedDealers = if (isChecked) {
                                            selectedDealers - dealer
                                        } else {
                                            selectedDealers + dealer
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { toggleDealer() }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { checked ->
                                                selectedDealers = if (checked) {
                                                    selectedDealers + dealer
                                                } else {
                                                    selectedDealers - dealer
                                                }
                                            }
                                        )
                                        Text(
                                            text = dealer.uppercase(Locale.getDefault()),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                appliedResults = allSchedules.filter { item ->
                                    val matchesDate = if (dateFilterEnabled) {
                                        val d = parseDateSafe(item.pmsDateIso)
                                        d != null && !d.isBefore(startDate) && !d.isAfter(endDate)
                                    } else {
                                        true
                                    }
                                    val matchesDealer = if (dealerFilterEnabled) {
                                        item.dealerName.trim() in selectedDealers
                                    } else {
                                        true
                                    }
                                    matchesDate && matchesDealer
                                }
                                hasAppliedFilter = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("CHECK")
                        }
                    }
                }
            }

            // Share Checked Items Button (Required WhatsApp Format)
            val checkedOtherItems = displayedList.filter { selectedAllScheduleIds[it.id] == true }
            if (displayedList.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            if (checkedOtherItems.isEmpty()) {
                                Toast.makeText(context, "Tick at least one schedule to share", Toast.LENGTH_SHORT).show()
                            } else {
                                val text = formatWhatsAppShareList(checkedOtherItems)
                                shareToWhatsApp(context, text)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share Ticked on WhatsApp (${checkedOtherItems.size})")
                    }

                    if (checkedOtherItems.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { selectedAllScheduleIds.clear() }
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }

            // Result Cards (with Checkboxes on every row)
            if ((dateFilterEnabled || dealerFilterEnabled) && !hasAppliedFilter) {
                Text(
                    text = "Select filter criteria above and press CHECK.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (displayedList.isEmpty()) {
                Text(
                    text = "No schedules found for this selection.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                displayedList.forEach { item ->
                    val isTicked = selectedAllScheduleIds[item.id] == true
                    ElevatedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedAllScheduleIds[item.id] = !isTicked }
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isTicked,
                                onCheckedChange = { selectedAllScheduleIds[item.id] = it }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${item.customerName} : ${item.pmsLabel} : ${item.pmsDateIso}",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Dealer: ${item.dealerName} • Alert Date: ${item.reminderDateIso}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatWhatsAppShareList(items: List<PmsEntity>): String {
    if (items.isEmpty()) return ""
    return items.mapIndexed { index, item ->
        "${index + 1}. Customer Name: ${item.customerName}; PMS Details : ${item.pmsLabel} ; Due Date : ${item.pmsDateIso}"
    }.joinToString("\n")
}

private fun showDatePicker(context: Context, initialDate: LocalDate, onDateSelected: (LocalDate) -> Unit) {
    val cal = Calendar.getInstance().apply {
        set(initialDate.year, initialDate.monthValue - 1, initialDate.dayOfMonth)
    }
    DatePickerDialog(
        context,
        { _, year, month, dayOfMonth ->
            onDateSelected(LocalDate.of(year, month + 1, dayOfMonth))
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH)
    ).show()
}

private fun shareToWhatsApp(context: Context, text: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        setPackage("com.whatsapp")
    }
    try {
        context.startActivity(sendIntent)
    } catch (_: ActivityNotFoundException) {
        val fallback = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(fallback, "Share PMS Reminder"))
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("PMS Reminder", text))
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}
