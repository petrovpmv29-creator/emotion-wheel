package ru.therapycopilot.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.therapycopilot.domain.Approach
import ru.therapycopilot.domain.DemoScripts
import ru.therapycopilot.domain.HintKind
import ru.therapycopilot.domain.OutputDevice
import ru.therapycopilot.domain.SessionMode
import ru.therapycopilot.domain.SpeakerRole
import ru.therapycopilot.session.CopilotUiState
import ru.therapycopilot.session.Screen

@Composable
fun TherapyApp(
    state: CopilotUiState,
    onMode: (SessionMode) -> Unit,
    onApproach: (Approach) -> Unit,
    onGoal: (String) -> Unit,
    onScript: (String) -> Unit,
    onConsent: (Boolean) -> Unit,
    onStart: () -> Unit,
    onConfirmTraining: () -> Unit,
    onNextDemo: () -> Unit,
    onManual: (String, SpeakerRole) -> Unit,
    onRole: (SpeakerRole) -> Unit,
    onHint: () -> Unit,
    onAlternative: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    paused: Boolean,
    onFinish: () -> Unit,
    onImportModel: () -> Unit,
    onRefreshOutputs: () -> Unit,
    onSelectOutput: (OutputDevice) -> Unit,
    onConfirmHeadphone: (Boolean) -> Unit,
    onProbe: () -> Unit,
) {
    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            when (state.screen) {
                Screen.START -> StartScreen(
                    state, onMode, onApproach, onGoal, onScript, onStart,
                    onImportModel, onRefreshOutputs, onSelectOutput, onConfirmHeadphone, onProbe,
                )
                Screen.CONSENT -> ConsentScreen(state, onConsent, onConfirmTraining, onFinish)
                Screen.SESSION -> SessionScreen(
                    state, onNextDemo, onManual, onRole, onHint, onAlternative, onPause, onResume, paused, onFinish,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StartScreen(
    state: CopilotUiState,
    onMode: (SessionMode) -> Unit,
    onApproach: (Approach) -> Unit,
    onGoal: (String) -> Unit,
    onScript: (String) -> Unit,
    onStart: () -> Unit,
    onImportModel: () -> Unit,
    onRefreshOutputs: () -> Unit,
    onSelectOutput: (OutputDevice) -> Unit,
    onConfirmHeadphone: (Boolean) -> Unit,
    onProbe: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Therapy Copilot", style = MaterialTheme.typography.headlineSmall)
        Text("Учебный прототип. Не использовать с реальными клиентами.")
        Text("Подсказки строят ${state.engineTitle}, не языковая модель.")
        Text(state.status)

        Text("Режим")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.mode == SessionMode.DEMO,
                onClick = { onMode(SessionMode.DEMO) },
                label = { Text("Демо") },
            )
            FilterChip(
                selected = state.mode == SessionMode.TRAINING,
                onClick = { onMode(SessionMode.TRAINING) },
                label = { Text("Ролевая тренировка") },
            )
        }

        Text("Подход")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Approach.entries.forEach { approach ->
                FilterChip(
                    selected = state.approach == approach,
                    onClick = { onApproach(approach) },
                    label = { Text(approach.label) },
                )
            }
        }

        OutlinedTextField(
            value = state.goal,
            onValueChange = onGoal,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Цель встречи") },
            singleLine = true,
        )
        Text("Длительность по умолчанию: ${state.plannedMinutes} минут. Таймер сам встречу не завершает.")

        if (state.mode == SessionMode.DEMO) {
            Text("Учебный сценарий")
            DemoScripts.all.forEach { script ->
                FilterChip(
                    selected = state.scriptId == script.id,
                    onClick = { onScript(script.id) },
                    label = { Text(script.title) },
                )
            }
        } else {
            Text("В тренировке микрофон слышит обоих участников. Запись не начинается до согласия и разрешения.")
        }

        Text(state.modelMessage)
        OutlinedButton(onClick = onImportModel, modifier = Modifier.fillMaxWidth()) {
            Text("Импортировать модель Vosk")
        }

        Text("Голос по умолчанию выключен. Системная громкость не меняется.")
        OutlinedButton(onClick = onRefreshOutputs, modifier = Modifier.fillMaxWidth()) {
            Text("Показать доступные выходы")
        }
        state.outputs.forEach { device ->
            OutlinedButton(
                onClick = { onSelectOutput(device) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("${device.name}: ${device.kind}")
            }
        }
        if (state.awaitingHeadphoneConfirm) {
            Text("Это наушник, а не колонка и не автомобиль?")
            Button(onClick = { onConfirmHeadphone(true) }) { Text("Да, это наушник") }
            OutlinedButton(onClick = { onConfirmHeadphone(false) }) { Text("Нет, только текст") }
        }
        Button(onClick = onProbe, modifier = Modifier.fillMaxWidth()) {
            Text("Проверка звука")
        }
        Text("Фактический выход: ${state.outputRoute}")

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .semantics { contentDescription = "Начать" },
        ) { Text("Начать") }
    }
}

@Composable
private fun ConsentScreen(
    state: CopilotUiState,
    onConsent: (Boolean) -> Unit,
    onConfirmTraining: () -> Unit,
    onFinish: () -> Unit,
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Ролевая тренировка", style = MaterialTheme.typography.headlineSmall)
        Text("Микрофон будет слышать обоих участников учебной беседы.")
        Text("Это не работа с реальным клиентом.")
        androidx.compose.foundation.layout.Row {
            Checkbox(checked = state.consent, onCheckedChange = onConsent)
            Text("Все участники учебной беседы согласны")
        }
        Text(state.status)
        Button(onClick = onConfirmTraining, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text("Разрешить микрофон и начать")
        }
        OutlinedButton(onClick = onFinish, modifier = Modifier.fillMaxWidth()) {
            Text("Отмена")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionScreen(
    state: CopilotUiState,
    onNextDemo: () -> Unit,
    onManual: (String, SpeakerRole) -> Unit,
    onRole: (SpeakerRole) -> Unit,
    onHint: () -> Unit,
    onAlternative: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    paused: Boolean,
    onFinish: () -> Unit,
) {
    var manual by remember { mutableStateOf("") }
    val minutes = state.elapsedSeconds / 60
    val seconds = state.elapsedSeconds % 60
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Таймер %02d:%02d из %d мин".format(minutes, seconds, state.plannedMinutes))
            Text(state.micLabel)
            Text("Вход: ${state.inputRoute}")
            Text("Выход: ${state.outputRoute}")
            Text("Последняя реплика")
            Text(state.lastLine.ifBlank { "Пока нет" })
            if (state.partial.isNotBlank()) Text("Сейчас слышно незавершённую фразу")
            Text("Роль: ${state.lastRole.label}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onRole(SpeakerRole.CLIENT) }) { Text("Клиент") }
                OutlinedButton(onClick = { onRole(SpeakerRole.SPECIALIST) }) { Text("Специалист") }
                OutlinedButton(onClick = { onRole(SpeakerRole.UNCLEAR) }) { Text("Неясно") }
            }
            if (state.mode == SessionMode.DEMO) {
                Button(onClick = onNextDemo, modifier = Modifier.fillMaxWidth()) {
                    Text("Следующая реплика")
                }
            }
            OutlinedTextField(
                value = manual,
                onValueChange = { manual = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Ручной ввод реплики") },
            )
            OutlinedButton(
                onClick = {
                    onManual(manual, SpeakerRole.UNCLEAR)
                    manual = ""
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Добавить реплику") }

            val hint = state.hint
            if (hint != null) {
                Text("Тип: ${hint.kind}")
                Text("Подход: ${hint.approach.label}")
                if (hint.kind == HintKind.PAUSE) {
                    Text("Сейчас уместнее пауза. Звука нет.")
                } else {
                    Text(hint.phrase, style = MaterialTheme.typography.titleMedium)
                }
                Text(hint.rationale)
            }
            Text(state.status)
        }

        Button(
            onClick = onHint,
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .semantics { contentDescription = "Подсказка" },
        ) { Text("Подсказка") }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onAlternative, modifier = Modifier.semantics { contentDescription = "Другой вариант" }) {
                Text("Другой вариант")
            }
            OutlinedButton(onClick = onPause, modifier = Modifier.semantics { contentDescription = "Пауза" }) {
                Text("Пауза")
            }
            if (paused) {
                OutlinedButton(onClick = onResume, modifier = Modifier.semantics { contentDescription = "Продолжить" }) {
                    Text("Продолжить")
                }
            }
            OutlinedButton(onClick = onFinish, modifier = Modifier.semantics { contentDescription = "Завершить" }) {
                Text("Завершить")
            }
        }
    }
}
