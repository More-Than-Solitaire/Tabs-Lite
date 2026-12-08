package com.gbros.tabslite.ui.tab

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.tooling.preview.Preview
import com.gbros.tabslite.R
import com.gbros.tabslite.ui.theme.AppTheme

@Composable
fun UseFlatsToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val label = stringResource(R.string.tab_use_flats)
    OutlinedIconToggleButton (
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.semantics { contentDescription = label },
    ) {
        Text(text = "b", fontStyle = FontStyle.Italic)
    }
}


@Preview
@Composable
private fun UseFlatsTogglePreview() {
    AppTheme {
        Column {
            UseFlatsToggle(true, {})
            UseFlatsToggle(false, {})
        }
    }
}