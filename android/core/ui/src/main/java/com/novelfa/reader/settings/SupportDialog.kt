package com.novelfa.reader.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.novelfa.reader.R

/** Support prompt dialog (fa text from the Task 4 map). WPF parity:
 * the Windows SupportToast is a clickable pill opening
 * Daramet.com/NovelFa, so this dialog's affirmative action opens the
 * same link. The old wiring had it backwards: «باشه» only dismissed
 * and the link hid behind «دونیت», so tapping «باشه» — the button
 * anyone taps first — did nothing at all, while About's link row
 * (same Intent) worked fine. */
@Composable
fun SupportDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.support_novelfa)) },
        text = { Text(stringResource(R.string.thank_you_from_the_bottom_of_our_hearts_for_helping_our)) },
        confirmButton = {
            TextButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("http://Daramet.com/NovelFa"))
                    )
                }
                onDismiss()
            }) {
                Text(stringResource(R.string.ok_2))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        }
    )
}
