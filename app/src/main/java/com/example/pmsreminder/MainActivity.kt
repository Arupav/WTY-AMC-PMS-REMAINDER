package com.example.pmsreminder

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import com.example.pmsreminder.data.ExcelParser
import com.example.pmsreminder.data.PmsStorage
import com.example.pmsreminder.ui.PmsScreen
import com.example.pmsreminder.worker.PmsReminderWorker
import com.example.pmsreminder.worker.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private var incomingNotificationText by mutableStateOf<String?>(null)
    private var isImportingExcel by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        incomingNotificationText = intent?.getStringExtra(PmsReminderWorker.EXTRA_REMINDER_TEXT)

        // Load saved schedules on IO dispatcher so UI thread stays responsive at startup
        lifecycleScope.launch(Dispatchers.IO) {
            PmsStorage.load(this@MainActivity)
            ReminderScheduler.scheduleDailyAt9AM(this@MainActivity)
        }

        setContent {
            MaterialTheme {
                val allSchedules by PmsStorage.schedules.collectAsState()

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                val excelPickerLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri: Uri? ->
                    if (uri != null) {
                        importExcelFile(uri)
                    }
                }

                PmsScreen(
                    allSchedules = allSchedules,
                    notificationMessage = incomingNotificationText,
                    isImporting = isImportingExcel,
                    onUploadExcelClick = {
                        if (!isImportingExcel) {
                            excelPickerLauncher.launch(
                                arrayOf(
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                    "application/vnd.ms-excel",
                                    "*/*"
                                )
                            )
                        }
                    },
                    onTestNotificationClick = {
                        lifecycleScope.launch(Dispatchers.IO) {
                            ReminderScheduler.runImmediateCheck(this@MainActivity)
                            withContext(Dispatchers.Main) {
                                Toast.makeText(this@MainActivity, "Checked 7-day reminders", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incomingNotificationText = intent.getStringExtra(PmsReminderWorker.EXTRA_REMINDER_TEXT)
    }

    private fun importExcelFile(uri: Uri) {
        isImportingExcel = true
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val parsed = contentResolver.openInputStream(uri)?.use { stream ->
                    ExcelParser.parse(stream)
                }.orEmpty()

                if (parsed.isNotEmpty()) {
                    PmsStorage.saveAll(this@MainActivity, parsed)
                }

                withContext(Dispatchers.Main) {
                    isImportingExcel = false
                    val msg = if (parsed.isNotEmpty()) {
                        "Imported ${parsed.size} PMS schedules"
                    } else {
                        "No valid PMS rows found in Excel (.xlsx)"
                    }
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }
            } catch (t: Throwable) {
                withContext(Dispatchers.Main) {
                    isImportingExcel = false
                    Toast.makeText(
                        this@MainActivity,
                        "Failed to read Excel file: ${t.localizedMessage ?: "Unsupported file"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }
}
