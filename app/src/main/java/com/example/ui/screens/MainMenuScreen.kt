package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.ActiveRunEntity
import com.example.ui.components.GothicDivider
import com.example.ui.components.IronPrimaryButton
import com.example.ui.components.IronSecondaryButton
import com.example.ui.theme.AntiqueBrass
import com.example.ui.theme.AshLinen
import com.example.ui.theme.BrassBright
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ParchmentInk

@Composable
fun MainMenuScreen(
    activeRun: ActiveRunEntity?,
    availableUpdateVersion: String?,
    onPlay: () -> Unit,
    onOpenCamp: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenUpdate: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_camp_backdrop_1797592978711),
            contentDescription = stringResource(R.string.cd_camp_backdrop),
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to ObsidianVoid.copy(alpha = 0.90f),
                            0.32f to ObsidianVoid.copy(alpha = 0.42f),
                            0.62f to ObsidianVoid.copy(alpha = 0.68f),
                            1.0f to ObsidianVoid.copy(alpha = 0.98f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = MaterialTheme.typography.displayLarge,
                    color = ParchmentInk,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                GothicDivider(modifier = Modifier.widthIn(max = 240.dp))
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.app_subtitle).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = AntiqueBrass,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(48.dp))

                val playLabel = if (activeRun != null) {
                    stringResource(R.string.menu_continue_button, activeRun.floor)
                } else {
                    stringResource(R.string.menu_play_button)
                }
                IronPrimaryButton(
                    text = playLabel,
                    onClick = onPlay,
                    icon = Icons.Filled.PlayArrow,
                    modifier = Modifier.fillMaxWidth(),
                    tag = "menu_play_button"
                )

                Spacer(Modifier.height(10.dp))

                IronSecondaryButton(
                    text = stringResource(R.string.menu_camp_button),
                    onClick = onOpenCamp,
                    icon = Icons.Filled.Shield,
                    modifier = Modifier.fillMaxWidth(),
                    tag = "menu_camp_button"
                )

                Spacer(Modifier.height(10.dp))

                IronSecondaryButton(
                    text = stringResource(R.string.menu_settings_button),
                    onClick = onOpenSettings,
                    icon = Icons.Filled.Settings,
                    modifier = Modifier.fillMaxWidth(),
                    tag = "menu_settings_button"
                )

                if (availableUpdateVersion != null) {
                    Spacer(Modifier.height(10.dp))
                    IronSecondaryButton(
                        text = stringResource(R.string.camp_update_available_badge, availableUpdateVersion),
                        onClick = onOpenUpdate,
                        icon = Icons.Filled.Download,
                        borderColor = BrassBright,
                        modifier = Modifier.fillMaxWidth(),
                        tag = "menu_update_button"
                    )
                }

                Spacer(Modifier.height(28.dp))

                Text(
                    text = stringResource(R.string.menu_version_tag, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.labelSmall,
                    color = AshLinen.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("menu_version_label")
                )
            }
        }
    }
}
