package com.gbros.tabslite.utilities

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import com.gbros.tabslite.R

/**
 * Open the system's file picker with [input], or say there's none: some devices have no app to pick or
 * save files with
 */
fun <I> ActivityResultLauncher<I>.launchFilePicker(context: Context, input: I) {
    try {
        launch(input)
    } catch (ex: ActivityNotFoundException) {
        AppLog.w(TAG, "No app can pick files", ex)
        Toast.makeText(context, R.string.message_no_file_picker, Toast.LENGTH_LONG).show()
    }
}
