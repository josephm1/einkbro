package info.plateaukao.einkbro.view.dialog

import android.app.Activity
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import info.plateaukao.einkbro.R
import info.plateaukao.einkbro.unit.HelperUnit
import info.plateaukao.einkbro.unit.ViewUnit
import info.plateaukao.einkbro.unit.WebAppDetector
import info.plateaukao.einkbro.view.EBToast
import info.plateaukao.einkbro.view.compose.MyTheme
import info.plateaukao.einkbro.view.dialog.compose.ThemedCheckbox

class ShortcutEditDialog(
    private val activity: Activity,
    private val title: String,
    private val url: String,
    private val bitmap: Bitmap?,
    private val app: WebAppDetector.WebApp?,
    private val appIcon: Bitmap?,
) {
    private var editedTitle by mutableStateOf<String?>(null)
    private var editedUrl by mutableStateOf<String?>(null)
    private var isWebApp by mutableStateOf(app != null)
    private val label get() = editedTitle ?: (if (isWebApp) app?.name else null) ?: title
    private val target get() = editedUrl ?: (if (isWebApp) app?.startUrl else null) ?: url
    private val icon get() = if (isWebApp) appIcon ?: bitmap else bitmap

    fun show() {
        val composeView = ComposeView(activity).apply {
            setViewTreeLifecycleOwner(activity as androidx.lifecycle.LifecycleOwner)
            setViewTreeSavedStateRegistryOwner(activity as androidx.savedstate.SavedStateRegistryOwner)
            setContent {
                MyTheme {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 15.dp)
                    ) {
                        OutlinedTextField(
                            value = label,
                            onValueChange = { editedTitle = it },
                            label = { Text(stringResource(R.string.dialog_title_hint)) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = TextFieldDefaults.outlinedTextFieldColors(
                                textColor = MaterialTheme.colors.onBackground,
                                cursorColor = MaterialTheme.colors.onBackground,
                            ),
                        )
                        OutlinedTextField(
                            value = target,
                            onValueChange = { editedUrl = it },
                            label = { Text(stringResource(R.string.dialog_url_hint)) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = TextFieldDefaults.outlinedTextFieldColors(
                                textColor = MaterialTheme.colors.onBackground,
                                cursorColor = MaterialTheme.colors.onBackground,
                            ),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .clickable {
                                    isWebApp = !isWebApp
                                },
                        ) {
                            icon?.let { Image(it.asImageBitmap(), null, Modifier.size(40.dp)) }
                            ThemedCheckbox(
                                checked = isWebApp,
                                onCheckedChange = { isWebApp = it },
                            )
                            Text(
                                text = stringResource(R.string.shortcut_open_as_web_app),
                                color = MaterialTheme.colors.onBackground,
                            )
                        }
                    }
                }
            }
        }

        DialogManager(activity).showOkCancelDialog(
            title = activity.getString(if (app == null) R.string.menu_sc else R.string.install_web_app),
            view = composeView,
            okAction = {
                ViewUnit.hideKeyboard(activity)
                val requested = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    HelperUnit.createShortcut(activity, label.trim(), target.trim(), icon, isWebApp)
                if (!requested) EBToast.show(activity, R.string.toast_error)
            },
            cancelAction = { ViewUnit.hideKeyboard(activity) },
        )
    }
}
