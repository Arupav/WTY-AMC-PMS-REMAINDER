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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.pmsreminder.data.PmsEntity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PmsScreen(
    allSchedules: List<PmsEntity>,
    notificationMessage: String?,
    isImporting: Boolean = false,
    onUploadExcelClick: () -> Unit,
    onTestNotificationClick: () -> Unit
) {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }

    val wtySchedules = remember(allSchedules) {
        allSchedules.filter { it.contractType.equals("WTY", ignoreCase = true) }
    }
    val amcSchedules = remember(allSchedules) {
        allSchedules.filter { !it.contractType.equals("WTY", ignoreCase = true) }
    }

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        "WTY (${wtySchedules.size})",
        "AMC (${amcSchedules.size})"
    )

    if (isImporting) {
        Dialog(onDismissRequest = {}) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    Text(
                        text = "Loading Excel schedules...",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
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
                .fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onUploadExcelClick,
                    enabled = !isImporting,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isImporting) "Uploading..." else "Upload Excel (.xlsx)")
                }
                OutlinedButton(
                    onClick = onTestNotificationClick,
                    enabled = !isImporting
                ) {
                    Text("Check Now")
                }
            }

            TabRow(selectedTabIndex = selectedTabIndex) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTabIndex == index,
                        onClick = { selectedTabIndex = index },
                        text = {
                            Text(
                                text = title,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    )
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                if (selectedTabIndex == 0) {
                    ContractTabContent(
                        contractLabel = "WTY",
                        maxPmsCount = 3,
                        schedules = wtySchedules,
                        notificationMessage = notificationMessage,
                        today = today,
                        context = context
                    )
                } else {
                    ContractTabContent(
                        contractLabel = "AMC",
                        maxPmsCount = 4,
                        schedules = amcSchedules,
                        notificationMessage = notificationMessage,
                        today = today,
                        context = context
                    )
                }
            }
        }
    }
}

@Composable
private fun ContractTabContent(
    contractLabel: String,
    maxPmsCount: Int,
    schedules: List<PmsEntity>,
    notificationMessage: String?,
    today: LocalDate,
    context: Context
) {
    val dateById = remember(schedules) {
        val map = HashMap<Long, LocalDate>(schedules.size)
        for (item in schedules) {
            val d = runCatching { LocalDate.parse(item.pmsDateIso) }.getOrNull()
            if (d != null) map[item.id] = d
        }
        map
    }

    val dealerUpperById = remember(schedules) {
        val map = HashMap<Long, String>(schedules.size)
        for (item in schedules) {
            map[item.id] = item.dealerName.trim().uppercase(Locale.getDefault())
        }
        map
    }

    val upcoming7Days = remember(schedules, dateById, today) {
        val maxDate = today.plusDays(7)
        schedules.filter { item ->
            val pmsDate = dateById[item.id]
            pmsDate != null && !pmsDate.isBefore(today) && !pmsDate.isAfter(maxDate)
        }
    }

    val selected7DayIds = remember { mutableStateMapOf<Long, Boolean>() }
    LaunchedEffect(upcoming7Days) {
        for (item in upcoming7Days) {
            if (item.id !in selected7DayIds) {
                selected7DayIds[item.id] = true
            }
        }
    }

    val expandedDealers = remember { mutableStateMapOf<String, Boolean>() }
    val grouped7Days = remember(upcoming7Days) {
        upcoming7Days.groupBy { it.dealerName.ifBlank { "UNKNOWN DEALER" } }
    }

    var dateFilterEnabled by remember { mutableStateOf(false) }
    var dealerFilterEnabled by remember { mutableStateOf(false) }

    var startDate by remember { mutableStateOf(today) }
    var endDate by remember { mutableStateOf(today.plusDays(30)) }

    val allDealers = remember(schedules) {
        schedules
            .map { it.dealerName.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    }
    var dealerSearchQuery by remember(allDealers) { mutableStateOf("") }
    val filteredDealers = remember(allDealers, dealerSearchQuery) {
        val q = dealerSearchQuery.trim().uppercase(Locale.getDefault())
        if (q.isEmpty()) allDealers
        else allDealers.filter { it.uppercase(Locale.getDefault()).contains(q) }
    }
    var selectedDealers by remember(allDealers) { mutableStateOf(emptySet<String>()) }

    var appliedResults by remember(schedules) { mutableStateOf(schedules) }
    var hasAppliedFilter by remember(schedules) { mutableStateOf(false) }

    val selectedAllScheduleIds = remember { mutableStateMapOf<Long, Boolean>() }

    val displayedList = remember(
        schedules,
        dateFilterEnabled,
        dealerFilterEnabled,
        hasAppliedFilter,
        appliedResults
    ) {
        when {
            !dateFilterEnabled && !dealerFilterEnabled -> schedules
            hasAppliedFilter -> appliedResults
            else -> emptyList()
        }
    }

    val checked7DayItems = remember(upcoming7Days, selected7DayIds.toMap()) {
        upcoming7Days.filter { selected7DayIds[it.id] == true }
    }
    val checkedAllItems = remember(displayedList, selectedAllScheduleIds.toMap()) {
        displayedList.filter { selectedAllScheduleIds[it.id] == true }
    }

    val combinedSelectedItems = remember(checkedAllItems, checked7DayItems) {
        val seen = HashSet<Long>()
        val merged = ArrayList<PmsEntity>(checked7DayItems.size + checkedAllItems.size)
        for (item in checked7DayItems) {
            if (seen.add(item.id)) merged.add(item)
        }
        for (item in checkedAllItems) {
            if (seen.add(item.id)) merged.add(item)
        }
        merged
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header_info") {
                Text(
                    text = "$contractLabel Customers (Up to $maxPmsCount PMS)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            item(key = "alert_card") {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$contractLabel Customer PMS Alert (${upcoming7Days.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (grouped7Days.isNotEmpty()) {
                                FilledTonalButton(
                                    onClick = {
                                        val shareText = formatWhatsAppShareList(checked7DayItems)
                                        if (shareText.isBlank()) {
                                            Toast.makeText(context, "Select at least one schedule to share", Toast.LENGTH_SHORT).show()
                                        } else {
                                            shareToAnyApp(context, shareText)
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Share (${checked7DayItems.size})")
                                }
                            }
                        }

                        if (grouped7Days.isEmpty()) {
                            Text(
                                text = if (!notificationMessage.isNullOrBlank()) notificationMessage
                                else "No $contractLabel PMS due within the next 7 days.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        for (item in upcoming7Days) selected7DayIds[item.id] = true
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Select All")
                                }
                                OutlinedButton(
                                    onClick = {
                                        for (item in upcoming7Days) selected7DayIds[item.id] = false
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Unselect All")
                                }
                            }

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
                                                        text = "${item.customerName} : ${item.pmsLabel} : ${formatDdMmYyyy(item.pmsDateIso)}",
                                                        style = MaterialTheme.typography.bodyMedium
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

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
                                            shareToAnyApp(context, share7DayText)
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
            }

            item(key = "all_schedules_header") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "All $contractLabel Schedules (${schedules.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (displayedList.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = {
                                    val text = formatWhatsAppShareList(checkedAllItems)
                                    if (text.isBlank()) {
                                        Toast.makeText(context, "Tick at least one schedule to share", Toast.LENGTH_SHORT).show()
                                    } else {
                                        shareToAnyApp(context, text)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Share (${checkedAllItems.size})")
                            }
                        }
                    }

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
                                                        text = formatLocalDateDdMmYyyy(startDate),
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
                                                        text = formatLocalDateDdMmYyyy(endDate),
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
                                        OutlinedTextField(
                                            value = dealerSearchQuery,
                                            onValueChange = { dealerSearchQuery = it },
                                            singleLine = true,
                                            placeholder = { Text("SEARCH DEALER...") },
                                            leadingIcon = {
                                                Icon(Icons.Default.Search, contentDescription = "Search Dealer")
                                            },
                                            trailingIcon = {
                                                if (dealerSearchQuery.isNotEmpty()) {
                                                    IconButton(onClick = { dealerSearchQuery = "" }) {
                                                        Icon(Icons.Default.Clear, contentDescription = "Clear Search")
                                                    }
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 56.dp, max = 180.dp)
                                        ) {
                                            LazyColumn(
                                                contentPadding = PaddingValues(vertical = 4.dp)
                                            ) {
                                                if (filteredDealers.isEmpty()) {
                                                    item(key = "no_dealer_match") {
                                                        Text(
                                                            text = "NO MATCHING DEALER",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.padding(12.dp)
                                                        )
                                                    }
                                                } else {
                                                    items(
                                                        items = filteredDealers,
                                                        key = { it }
                                                    ) { dealer ->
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
                                                                .padding(horizontal = 8.dp, vertical = 2.dp),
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
                                        }
                                    }
                                }

                                Button(
                                    onClick = {
                                        val selectedUpper = selectedDealers
                                            .map { it.uppercase(Locale.getDefault()) }
                                            .toHashSet()
                                        appliedResults = schedules.filter { item ->
                                            val matchesDate = if (dateFilterEnabled) {
                                                val d = dateById[item.id]
                                                d != null && !d.isBefore(startDate) && !d.isAfter(endDate)
                                            } else {
                                                true
                                            }
                                            val matchesDealer = if (dealerFilterEnabled) {
                                                dealerUpperById[item.id] in selectedUpper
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

                    val isFilterActive = (dateFilterEnabled || dealerFilterEnabled) && hasAppliedFilter
                    if (!(dateFilterEnabled || dealerFilterEnabled) || hasAppliedFilter) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isFilterActive) {
                                    "Filter Result Total: ${displayedList.size} schedule(s)"
                                } else {
                                    "Total $contractLabel Schedules: ${displayedList.size}"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    if (displayedList.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    for (item in displayedList) selectedAllScheduleIds[item.id] = true
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Select All")
                            }
                            OutlinedButton(
                                onClick = {
                                    for (item in displayedList) selectedAllScheduleIds[item.id] = false
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Unselect All")
                            }
                        }
                    }

                    if ((dateFilterEnabled || dealerFilterEnabled) && !hasAppliedFilter) {
                        Text(
                            text = "Select filter criteria above and press CHECK.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (displayedList.isEmpty()) {
                        Text(
                            text = "No $contractLabel schedules found for this selection.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(
                items = displayedList,
                key = { it.id },
                contentType = { "schedule_card" }
            ) { item ->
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
                                text = "${item.customerName} : ${item.pmsLabel} : ${formatDdMmYyyy(item.pmsDateIso)}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "[${item.contractType}] Dealer: ${item.dealerName} • Alert Date: ${formatDdMmYyyy(item.reminderDateIso)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Surface(
            tonalElevation = 8.dp,
            shadowElevation = 8.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Selected: ${combinedSelectedItems.size}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Button(
                    onClick = {
                        val text = formatWhatsAppShareList(combinedSelectedItems)
                        if (text.isBlank()) {
                            Toast.makeText(context, "Select at least one schedule to share", Toast.LENGTH_SHORT).show()
                        } else {
                            shareToAnyApp(context, text)
                        }
                    }
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share")
                }
            }
        }
    }
}

private fun formatWhatsAppShareList(items: List<PmsEntity>): String {
    if (items.isEmpty()) return ""
    return items.mapIndexed { index, item ->
        "${index + 1}. Customer Name: ${item.customerName}; PMS Details : ${item.pmsLabel} ; Due Date : ${formatDdMmYyyy(item.pmsDateIso)}"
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

private fun shareToAnyApp(context: Context, text: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(sendIntent, "Share PMS Reminder")
    try {
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No messaging or sharing app found on this device", Toast.LENGTH_SHORT).show()
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("PMS Reminder", text))
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}

private val ddMmYyyyFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

private fun formatLocalDateDdMmYyyy(date: LocalDate): String {
    return date.format(ddMmYyyyFormatter)
}

private fun formatDdMmYyyy(isoDate: String): String {
    return runCatching {
        LocalDate.parse(isoDate.trim()).format(ddMmYyyyFormatter)
    }.getOrDefault(isoDate)
}
