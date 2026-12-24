package ru.therapycopilot

import android.Manifest
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.therapycopilot.session.Screen
import ru.therapycopilot.session.SessionViewModel
import ru.therapycopilot.ui.TherapyApp

class MainActivity : ComponentActivity() {
    private val viewModel: SessionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            var micGranted by remember {
                mutableStateOf(hasPermission(Manifest.permission.RECORD_AUDIO))
            }
            val micLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { granted ->
                micGranted = granted
                if (granted) viewModel.confirmTraining(true)
            }
            val bluetoothLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { viewModel.refreshOutputs() }
            val modelLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri -> if (uri != null) viewModel.importModel(uri) }

            LaunchedEffect(state.screen) {
                if (state.screen == Screen.SESSION) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            TherapyApp(
                state = state,
                onMode = viewModel::setMode,
                onApproach = viewModel::setApproach,
                onGoal = viewModel::setGoal,
                onScript = viewModel::setScript,
                onConsent = viewModel::setConsent,
                onStart = {
                    if (state.mode.name == "TRAINING") {
                        viewModel.requestStart(micGranted)
                    } else {
                        viewModel.requestStart(false)
                    }
                },
                onConfirmTraining = {
                    if (micGranted) {
                        viewModel.confirmTraining(true)
                    } else {
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onNextDemo = viewModel::nextDemoLine,
                onManual = viewModel::submitManual,
                onRole = viewModel::correctRole,
                onHint = { viewModel.requestHint(false) },
                onAlternative = { viewModel.requestHint(true) },
                onPause = viewModel::pause,
                onResume = { viewModel.resumeAfterPause(micGranted) },
                paused = state.paused,
                onFinish = viewModel::finish,
                onImportModel = { modelLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                onRefreshOutputs = {
                    if (!hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) {
                        bluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    }
                    viewModel.refreshOutputs()
                },
                onSelectOutput = viewModel::selectOutput,
                onConfirmHeadphone = viewModel::confirmSelectedIsHeadphone,
                onProbe = viewModel::runSoundProbe,
            )
        }
    }

    override fun onStop() {
        viewModel.onBackground()
        super.onStop()
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
}
