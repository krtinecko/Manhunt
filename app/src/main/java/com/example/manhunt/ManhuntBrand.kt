package com.example.manhunt

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
internal fun ManhuntLogo(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.manhunt_logo), contentDescription = null, modifier = modifier)
}

@Composable
internal fun ManhuntLaunchScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ManhuntLogo(Modifier.size(116.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displayMedium)
    }
}
