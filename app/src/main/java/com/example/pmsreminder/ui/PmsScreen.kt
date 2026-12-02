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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.pmsreminder.data.PmsEntity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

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
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val contractTabs = listOf("WTY", "AMC")

    val wtySchedules = remember(allSchedules) {
        allSchedules.filter { it.contractType.trim().uppercase() == "WTY" }
    }
    val amcSchedules = remember(allSchedules) {
        allSchedules.filter { it.contractType.trim().uppercase() != "WTY" }
    }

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
            TopAppBar(
                title = {
                    Text(
                        text = "WTY/AMC PMS Reminder",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onUploadExcelClick,
                    enabled = !isImporting,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isImporting) "Loading..." else "Upload Excel (.xlsx)")
                }
                OutlinedButton(
                    onClick = onTestNotificationClick,
                    enabled = !isImporting,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Check Now")
                }
            }

            TabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                contractTabs.forEachIndexed { index, title ->
                    val count = if (index == 0) wtySchedules.size else amcSchedules.size
                    Tab(
                        selected = selectedTabIndex == index,
                        onClick = { selectedTabIndex = index },
                        text = {
                            Text(
                                text = "$title ($count)",
                                fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    )
                }
            }

            val activeType = contractTabs[selectedTabIndex]
            val activeSchedules = if (selectedTabIndex == 0) wtySchedules else amcSchedules

            key(activeType) {
                ContractTabContent(
                    contractLabel = activeType,
                    tabSchedules = activeSchedules,
                    notificationMessage = notificationMessage,
                    context = context
                )
            }
        }
    }
}

@Composable
private fun ContractTabContent(
    contractLabel: String,
    tabSchedules: List<PmsEntity>,
    notificationMessage: String?,
    context: Context
) {
    val today = remember { LocalDate.now() }
    val formatter = remember { DateTimeFormatter.ISO_LOCAL_DATE }

    val dateById = remember(tabSchedules) {
        tabSchedules.associate { item ->
            item.id to runCatching { LocalDate.parse(item.pmsDateIso.trim(), formatter) }.getOrNull()
        }
    }

    val dealerUpperById = remember(tabSchedules) {
        tabSchedules.associate { item ->
            item.id to item.dealerName.trim().ifEmpty { "UNASSIGNED DEALER" }.uppercase()
        }
    }

    val upcoming7Days = remember(tabSchedules, dateById, today) {
        tabSchedules.filter { item ->
            val due = dateById[item.id] ?: return@filter false
            val days = ChronoUnit.DAYS.between(today, due)
            days in 0..7
        }
    }

    val upcomingGroupedByDealer = remember(upcoming7Days, dealerUpperById) {
        upcoming7Days
            .groupBy { dealerUpperById[it.id] ?: "UNASSIGNED DEALER" }
            .toSortedMap()
    }

    var expandedDealers by remember { mutableStateOf(setOf<String>()) }
    var checked7DayIds by remember(upcoming7Days) {
        mutableStateOf(upcoming7Days.map { it.id }.toSet())
    }

    var isDateFilterExpanded by remember { mutableStateOf(false) }
    var isDealerFilterExpanded by remember { mutableStateOf(false) }

    var fromDate by remember { mutableStateOf(today) }
    var toDate by remember { mutableStateOf(today.plusDays(30)) }
    var appliedDateRange by remember { mutableStateOf<Pair<LocalDate, LocalDate>?>(null) }

    val allDealers = remember(tabSchedules, dealerUpperById) {
        tabSchedules
            .map { dealerUpperById[it.id] ?: "UNASSIGNED DEALER" }
            .distinct()
            .sorted()
    }

    var dealerSearchQuery by remember { mutableStateOf("") }
    var selectedDealers by remember(allDealers) { mutableStateOf(allDealers.toSet()) }
    var appliedDealers by remember { mutableStateOf<Set<String>?>(null) }

    val filteredDealersForDropdown = remember(allDealers, dealerSearchQuery) {
        val query = dealerSearchQuery.trim().uppercase()
        if (query.isEmpty()) allDealers else allDealers.filter { it.contains(query) }
    }

    val filteredSchedules = remember(tabSchedules, dateById, dealerUpperById, appliedDateRange, appliedDealers) {
        tabSchedules.filter { item ->
            val matchesDate = appliedDateRange?.let { (start, end) ->
                val due = dateById[item.id] ?: return@let false
                !due.isBefore(start) && !due.isAfter(end)
            } ?: true

            val matchesDealer = appliedDealers?.let { allowed ->
                val dealer = dealerUpperById[item.id] ?: "UNASSIGNED DEALER"
                dealer in allowed
            } ?: true

            matchesDate && matchesDealer
        }
    }

    var checkedAllIds by remember(tabSchedules) { mutableStateOf(setOf<Long>()) }

    val selected7DayItems = remember(upcoming7Days, checked7DayIds) {
        upcoming7Days.filter { it.id in checked7DayIds }
    }
    val selectedFilteredItems = remember(filteredSchedules, checkedAllIds) {
        filteredSchedules.filter { it.id in checkedAllIds }
    }

    val combinedSelectedItems = remember(selected7DayItems, selectedFilteredItems) {
        val seen = HashSet<Long>()
        val result = ArrayList<PmsEntity>()
        for (item in selected7DayItems) {
            if (seen.add(item.id)) result.add(item)
        }
        for (item in selectedFilteredItems) {
            if (seen.add(item.id)) result.add(item)
        }
        result
    }

    fun openDatePicker(initialDate: LocalDate, onDateSelected: (LocalDate) -> Unit) {
        DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                onDateSelected(LocalDate.of(year, month + 1, dayOfMonth))
            },
            initialDate.year,
            initialDate.monthValue - 1,
            initialDate.dayOfMonth
        ).show()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 84.dp)
        ) {
            item(key = "section_7day_alert") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$contractLabel Customer PMS Alert (Next 7 Days)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    if (selected7DayItems.isEmpty()) {
                                        Toast.makeText(
                                            context,
                                            "Select at least one schedule to share",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        shareToAnyApp(
                                            context,
                                            formatShareList(selected7DayItems),
                                            "Share $contractLabel 7-Day PMS Alert"
                                        )
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Share (${selected7DayItems.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "TOTAL ALERT COUNT: ${upcoming7Days.size}  |  SELECTED: ${selected7DayItems.size}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }

                        if (upcoming7Days.isEmpty()) {
                            Text(
                                text = if (!notificationMessage.isNullOrBlank()) notificationMessage
                                else "No $contractLabel schedules due within the next 7 days.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        checked7DayIds = upcoming7Days.map { it.id }.toSet()
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Select All", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = { checked7DayIds = emptySet() },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text("Unselect All", style = MaterialTheme.typography.labelSmall)
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        if (selected7DayItems.isEmpty()) {
                                            Toast.makeText(
                                                context,
                                                "Select at least one schedule to copy",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        } else {
                                            copyToClipboard(context, formatShareList(selected7DayItems))
                                        }
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.ContentCopy,
                                        contentDescription = "Copy Selected",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            upcomingGroupedByDealer.forEach { (dealerName, dealerItems) ->
                                val isExpanded = dealerName in expandedDealers
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    expandedDealers = if (isExpanded) {
                                                        expandedDealers - dealerName
                                                    } else {
                                                        expandedDealers + dealerName
                                                    }
                                                }
                                                .padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = if (isExpanded) Icons.Default.Remove else Icons.Default.Add,
                                                contentDescription = if (isExpanded) "Collapse" else "Expand",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "$dealerName (${dealerItems.size})",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }

                                        if (isExpanded) {
                                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                            dealerItems.forEach { item ->
                                                val isChecked = item.id in checked7DayIds
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            checked7DayIds = if (isChecked) {
                                                                checked7DayIds - item.id
                                                            } else {
                                                                checked7DayIds + item.id
                                                            }
                                                        }
                                                        .padding(vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Checkbox(
                                                        checked = isChecked,
                                                        onCheckedChange = { checked ->
                                                            checked7DayIds = if (checked) {
                                                                checked7DayIds + item.id
                                                            } else {
                                                                checked7DayIds - item.id
                                                            }
                                                        }
                                                    )
                                                    Text(
                                                        text = "${item.customerName} : ${item.pmsLabel} : ${item.pmsDateIso}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "section_all_header_filters") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "All $contractLabel Schedules (${tabSchedules.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                if (selectedFilteredItems.isEmpty()) {
                                    Toast.makeText(
                                        context,
                                        "Tick at least one schedule to share",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    shareToAnyApp(
                                        context,
                                        formatShareList(selectedFilteredItems),
                                        "Share $contractLabel PMS Schedules"
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(
                                Icons.Default.Share,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Share (${selectedFilteredItems.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = isDateFilterExpanded || appliedDateRange != null,
                            onClick = { isDateFilterExpanded = !isDateFilterExpanded },
                            label = {
                                Text(
                                    text = "PMS SCHEDULE BY DATE",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.CalendarMonth,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )

                        FilterChip(
                            selected = isDealerFilterExpanded || appliedDealers != null,
                            onClick = { isDealerFilterExpanded = !isDealerFilterExpanded },
                            label = {
                                Text(
                                    text = "PMS SCHEDULE BY DEALER",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Store,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (isDateFilterExpanded) {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "SELECT DATE RANGE",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    SymmetricDateCapsule(
                                        label = "FROM",
                                        dateText = fromDate.format(formatter),
                                        onClick = { openDatePicker(fromDate) { fromDate = it } },
                                        modifier = Modifier.weight(1f)
                                    )
                                    SymmetricDateCapsule(
                                        label = "TO",
                                        dateText = toDate.format(formatter),
                                        onClick = { openDatePicker(toDate) { toDate = it } },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    if (appliedDateRange != null) {
                                        TextButton(onClick = { appliedDateRange = null }) {
                                            Text("CLEAR DATE", fontWeight = FontWeight.Bold)
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Button(
                                        onClick = {
                                            val start = if (fromDate.isAfter(toDate)) toDate else fromDate
                                            val end = if (toDate.isBefore(fromDate)) fromDate else toDate
                                            appliedDateRange = start to end
                                        },
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("CHECK", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    if (isDealerFilterExpanded) {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "SELECT DEALER(S)",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TextButton(
                                            onClick = { selectedDealers = allDealers.toSet() },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                        ) {
                                            Text("SELECT ALL", style = MaterialTheme.typography.labelSmall)
                                        }
                                        TextButton(
                                            onClick = { selectedDealers = emptySet() },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                        ) {
                                            Text("CLEAR", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = dealerSearchQuery,
                                    onValueChange = { dealerSearchQuery = it.uppercase() },
                                    singleLine = true,
                                    placeholder = {
                                        Text(
                                            text = "SEARCH DEALER...",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Search,
                                            contentDescription = "Search Dealer",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    trailingIcon = {
                                        if (dealerSearchQuery.isNotEmpty()) {
                                            IconButton(onClick = { dealerSearchQuery = "" }) {
                                                Icon(
                                                    Icons.Default.Clear,
                                                    contentDescription = "Clear Search",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 180.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    if (filteredDealersForDropdown.isEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "NO DEALER FOUND",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .verticalScroll(rememberScrollState())
                                                .padding(vertical = 4.dp)
                                        ) {
                                            filteredDealersForDropdown.forEach { dealer ->
                                                val isChecked = dealer in selectedDealers
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            selectedDealers = if (isChecked) {
                                                                selectedDealers - dealer
                                                            } else {
                                                                selectedDealers + dealer
                                                            }
                                                        }
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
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
                                                        text = dealer,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.Medium,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    if (appliedDealers != null) {
                                        TextButton(onClick = { appliedDealers = null }) {
                                            Text("RESET DEALER", fontWeight = FontWeight.Bold)
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Button(
                                        onClick = { appliedDealers = selectedDealers },
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("CHECK", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "FILTER RESULT TOTAL: ${filteredSchedules.size}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "SELECTED: ${selectedFilteredItems.size}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (filteredSchedules.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    checkedAllIds = filteredSchedules.map { it.id }.toSet()
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text("Select All", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { checkedAllIds = emptySet() },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text("Unselect All", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            if (filteredSchedules.isEmpty()) {
                item(key = "empty_filtered_list") {
                    Text(
                        text = "No $contractLabel schedules match the selected filter.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
            } else {
                items(
                    items = filteredSchedules,
                    key = { it.id }
                ) { item ->
                    val isChecked = item.id in checkedAllIds
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                checkedAllIds = if (isChecked) {
                                    checkedAllIds - item.id
                                } else {
                                    checkedAllIds + item.id
                                }
                            },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    checkedAllIds = if (checked) {
                                        checkedAllIds + item.id
                                    } else {
                                        checkedAllIds - item.id
                                    }
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${item.customerName} : ${item.pmsLabel} : ${item.pmsDateIso}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Dealer: ${dealerUpperById[item.id] ?: "UNASSIGNED DEALER"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            shadowElevation = 8.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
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
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = {
                        if (combinedSelectedItems.isEmpty()) {
                            Toast.makeText(
                                context,
                                "Select at least one schedule to share",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            shareToAnyApp(
                                context,
                                formatShareList(combinedSelectedItems),
                                "Share $contractLabel PMS Schedules"
                            )
                        }
                    },
                    shape = RoundedCornerShape(50)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Share (${combinedSelectedItems.size})",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun SymmetricDateCapsule(
    label: String,
    dateText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = dateText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun formatShareList(items: List<PmsEntity>): String {
    return items.mapIndexed { index, item ->
        "${index + 1}. Customer Name: ${item.customerName}; PMS Details : ${item.pmsLabel} ; Due Date : ${item.pmsDateIso}"
    }.joinToString("\n")
}

private fun shareToAnyApp(context: Context, message: String, chooserTitle: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, message)
    }
    val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No messaging or sharing app found on this device", Toast.LENGTH_SHORT).show()
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("PMS Schedules", text))
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}
