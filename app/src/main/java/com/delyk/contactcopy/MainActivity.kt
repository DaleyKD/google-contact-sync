package com.delyk.contactcopy

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.delyk.contactcopy.ui.CopyScreen
import com.delyk.contactcopy.ui.CopyViewModel
import com.delyk.contactcopy.ui.theme.ContactCopierTheme

private val PERMISSIONS = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)

class MainActivity : ComponentActivity() {
    private val model: CopyViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ContactCopierTheme {
                var granted by remember {
                    mutableStateOf(PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED })
                }
                val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    granted = it.values.all { allowed -> allowed }
                }
                if (granted) {
                    LaunchedEffect(Unit) { model.loadAccounts() }
                    CopyScreen(model)
                } else {
                    Scaffold { padding ->
                        Column(
                            Modifier.fillMaxSize().padding(padding).padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("Google Contact Ferry needs access to your contacts.", textAlign = TextAlign.Center)
                            Button(onClick = { ask.launch(PERMISSIONS) }, Modifier.padding(top = 16.dp)) { Text("Allow") }
                        }
                    }
                }
            }
        }
    }
}
