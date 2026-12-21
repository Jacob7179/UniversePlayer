package com.moriafly.universeplayer.ui.screen.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.moriafly.universeplayer.R
import com.moriafly.universeplayer.data.artwork.ArtworkPreferences
import com.moriafly.universeplayer.data.artwork.artworkSpeeds
import com.moriafly.universeplayer.ui.component.ArtworkVideoAccess.Grant
import com.moriafly.universeplayer.ui.component.ChoiceDialog
import com.moriafly.universeplayer.ui.component.LocalArtworkVideoAccess
import com.moriafly.universeplayer.ui.screen.player.playbackSpeedLabel
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioEditableText
import io.github.neoruaa.glasmio.ui.GlasmioListRow

@Composable
internal fun ArtworkSettings(
    settings: ArtworkPreferences,
    onChange: (ArtworkPreferences) -> Unit,
) {
    var choosingSpeed by rememberSaveable { mutableStateOf(false) }
    var editingNames by rememberSaveable { mutableStateOf(false) }
    SettingsGroup {
        SettingSwitch(R.string.animated_artwork, settings.enabled) {
            onChange(settings.copy(enabled = it))
        }
        SettingSwitch(R.string.artwork_loop_pause, settings.loopPause) {
            onChange(settings.copy(loopPause = it))
        }
        GlasmioListRow(
            title = stringResource(R.string.artwork_speed),
            detail = playbackSpeedLabel(settings.speedPercent),
            onClick = { choosingSpeed = true },
        )
        GlasmioListRow(
            title = stringResource(R.string.artwork_names),
            detail = settings.names.lineSequence().count { it.isNotBlank() }.toString(),
            onClick = { editingNames = true },
        )
        if (settings.enabled) {
            ArtworkAccessRow()
        }
    }

    if (choosingSpeed) {
        ChoiceDialog(R.string.artwork_speed, onDismiss = { choosingSpeed = false }) {
            item {
                SettingChoices(artworkSpeeds, settings.speedPercent, { playbackSpeedLabel(it) }) {
                    onChange(settings.copy(speedPercent = it))
                    choosingSpeed = false
                }
            }
        }
    }
    if (editingNames) {
        val title = stringResource(R.string.artwork_names)
        var names by rememberSaveable(stateSaver = TextFieldValue.Saver) {
            mutableStateOf(TextFieldValue(settings.names))
        }
        val dismiss = { editingNames = false }
        GlasmioAlertDialog(
            onDismissRequest = dismiss,
            title = title,
            message = stringResource(R.string.artwork_hint),
            buttons = listOf(
                GlasmioAlertButtonSpec(stringResource(R.string.cancel), dismiss, GlasmioAlertButtonRole.Cancel),
                GlasmioAlertButtonSpec(stringResource(R.string.save), {
                    onChange(settings.copy(names = names.text))
                    dismiss()
                }),
            ),
        ) {
            GlasmioEditableText(
                value = names,
                onValueChange = { names = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 108.dp, max = 200.dp).semantics { contentDescription = title },
                singleLine = false,
                textStyle = GlasmioTheme.typography.bodyLarge.copy(color = GlasmioTheme.colors.content),
            )
        }
    }
}

@Composable
private fun ArtworkAccessRow() {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val access = LocalArtworkVideoAccess.current
    var openSettings by rememberSaveable { mutableStateOf(false) }
    val permission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_VIDEO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access.refresh(context)
        openSettings = access.grant == Grant.NONE && activity?.shouldShowRequestPermissionRationale(permission) == false
    }
    val status = when (access.grant) {
        Grant.ALL -> R.string.artwork_access_all
        Grant.SELECTED -> R.string.artwork_access_selected
        Grant.NONE -> if (openSettings) R.string.artwork_access_settings else R.string.artwork_access_none
    }
    val request = {
        if (openSettings && access.grant == Grant.NONE) {
            val uri = Uri.fromParts("package", context.packageName, null)
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
        } else if (Build.VERSION.SDK_INT >= 34) {
            launcher.launch(arrayOf(permission, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
        } else {
            launcher.launch(arrayOf(permission))
        }
    }
    GlasmioListRow(
        title = stringResource(R.string.artwork_access),
        detail = stringResource(status),
        showDisclosure = false,
        onClick = if (access.grant == Grant.ALL) null else request,
    )
}
