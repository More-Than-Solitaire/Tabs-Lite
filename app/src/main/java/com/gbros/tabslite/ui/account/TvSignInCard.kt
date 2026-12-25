package com.gbros.tabslite.ui.account

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.TvSignIn
import com.gbros.tabslite.data.TvSignInState
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.utilities.AppLinks
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/**
 * Signs in on a TV without typing on it: a code to approve on a phone or computer, also as a QR code;
 * [onNewCode] gets another code once the last ones ran out.
 */
@Composable
fun TvSignInCard(state: TvSignInState, onNewCode: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
        Row(modifier = Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = stringResource(R.string.tv_sign_in_title), style = MaterialTheme.typography.titleLarge)
                when (state) {
                    TvSignInState.Starting -> Text(text = stringResource(R.string.tv_sign_in_getting_code))
                    TvSignInState.Offline -> Text(text = stringResource(R.string.tv_sign_in_offline))
                    TvSignInState.Paused -> {
                        Text(text = stringResource(R.string.tv_sign_in_paused))
                        Button(onClick = onNewCode) { Text(text = stringResource(R.string.tv_sign_in_new_code)) }
                    }
                    is TvSignInState.ShowCode -> {
                        Text(text = stringResource(R.string.tv_sign_in_instructions, TvSignIn.APPROVE_URL.removePrefix("https://")))
                        Text(
                            text = TvSignIn.formatCode(state.userCode),
                            style = MaterialTheme.typography.displayMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(text = stringResource(R.string.tv_sign_in_waiting), style = MaterialTheme.typography.bodyMedium)
                        // the address, since a TV has no browser to open a link in
                        Text(
                            text = stringResource(R.string.tv_terms_agree_sign_in, AppLinks.TERMS_OF_USE.removePrefix("https://")),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            if (state is TvSignInState.ShowCode) {
                QrCode(
                    text = TvSignIn.approveLink(state.userCode),
                    description = stringResource(R.string.tv_sign_in_qr_description),
                    modifier = Modifier.size(180.dp),
                )
            }
        }
    }
}

/** [text] as a QR code, black on white in either theme */
@Composable
private fun QrCode(text: String, description: String, modifier: Modifier = Modifier) {
    val matrix = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 2)) }
    Canvas(modifier = modifier.background(Color.White).semantics { contentDescription = description }) {
        val module = size.width / matrix.width
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                // a little bigger than a module, so there are no hairlines between them
                if (matrix[x, y]) drawRect(Color.Black, topLeft = Offset(x * module, y * module), size = Size(module + 0.5f, module + 0.5f))
            }
        }
    }
}

/** Preview of [TvSignInCard] showing a code */
@Composable
@Preview(widthDp = 700)
private fun TvSignInCardPreview() {
    AppTheme { TvSignInCard(state = TvSignInState.ShowCode("BCDFGHJK"), onNewCode = {}) }
}
