package com.yeehawitsjake.commexport

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yeehawitsjake.commexport.ui.CommExportApp
import com.yeehawitsjake.commexport.ui.theme.CommExportTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val permissions = arrayOf(
        Manifest.permission.READ_SMS,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_PHONE_NUMBERS,
        Manifest.permission.READ_CONTACTS,
    )

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            syncPermissions()
        }

    private val folderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                try {
                    contentResolver.takePersistableUriPermission(uri, flags)
                } catch (_: SecurityException) { /* best effort */ }
                viewModel.setTreeUri(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            CommExportTheme(mode = state.themeMode, dynamicColor = state.dynamicColor) {
                CommExportApp(
                    vm = viewModel,
                    onPickFolder = { folderLauncher.launch(null) },
                    onRequestPermissions = { permissionLauncher.launch(permissions) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncPermissions()
    }

    private fun syncPermissions() {
        viewModel.updatePermissions(
            sms = granted(Manifest.permission.READ_SMS),
            call = granted(Manifest.permission.READ_CALL_LOG),
            phone = granted(Manifest.permission.READ_PHONE_STATE),
            contacts = granted(Manifest.permission.READ_CONTACTS),
        )
    }

    private fun granted(perm: String): Boolean =
        ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
}
