package com.example.manhunt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.manhunt.ui.theme.ManhuntTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ManhuntTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    ConnectionScreen(
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionScreen(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val configured = SupabaseConnection.isConfigured
    var status by remember {
        mutableStateOf(if (configured) R.string.supabase_ready else R.string.supabase_missing_key)
    }

    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(R.string.app_name))
        Button(
            enabled = configured && status != R.string.supabase_checking,
            onClick = {
                status = R.string.supabase_checking
                scope.launch {
                    status = if (SupabaseConnection.isReachable()) {
                        R.string.supabase_connected
                    } else {
                        R.string.supabase_unreachable
                    }
                }
            }
        ) {
            Text(stringResource(R.string.supabase_check))
        }
        Text(stringResource(status))
    }
}

@Preview(showBackground = true)
@Composable
private fun ConnectionScreenPreview() {
    ManhuntTheme {
        ConnectionScreen()
    }
}
