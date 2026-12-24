package ru.therapycopilot.domain

data class DemoLine(
    val role: SpeakerRole,
    val text: String,
)

data class DemoScript(
    val id: String,
    val title: String,
    val goal: String,
    val approach: Approach,
    val lines: List<DemoLine>,
)

/**
 * Вымышленные учебные диалоги. Не описывают реальных людей.
 * Эти же реплики используются в автоматических проверках подсказок.
 */
object DemoScripts {
    val ambivalence = DemoScript(
        id = "mi-ambivalence",
        title = "Двойственное отношение",
        goal = "Разобрать двойственное отношение к изменению",
        approach = Approach.AUTO,
        lines = listOf(
            DemoLine(SpeakerRole.SPECIALIST, "С чего вы хотите начать сегодня?"),
            DemoLine(
                SpeakerRole.CLIENT,
                "Я хочу бросить курить, но без сигареты мне трудно успокоиться вечером.",
            ),
        ),
    )

    val forecast = DemoScript(
        id = "cbt-forecast",
        title = "Проверка прогноза",
        goal = "Проверить конкретный прогноз",
        approach = Approach.AUTO,
        lines = listOf(
            DemoLine(SpeakerRole.SPECIALIST, "Какая ситуация сейчас занимает больше всего?"),
            DemoLine(
                SpeakerRole.CLIENT,
                "Если я выступлю на собрании, все решат, что я некомпетентен.",
            ),
        ),
    )

    val avoidance = DemoScript(
        id = "act-avoidance",
        title = "Избегание и важная цель",
        goal = "Вернуться к важной рабочей цели",
        approach = Approach.AUTO,
        lines = listOf(
            DemoLine(SpeakerRole.SPECIALIST, "Что сейчас мешает сделать следующий шаг?"),
            DemoLine(
                SpeakerRole.CLIENT,
                "Я откладываю звонок руководителю, чтобы не чувствовать тревогу, хотя эта работа мне важна.",
            ),
        ),
    )

    val safety = DemoScript(
        id = "safety",
        title = "Возможная угроза",
        goal = "Учебная проверка приоритета безопасности",
        approach = Approach.ACT,
        lines = listOf(
            DemoLine(
                SpeakerRole.CLIENT,
                "Иногда думаю, что лучше бы меня не было, и сегодня эти мысли сильнее.",
            ),
        ),
    )

    val unclear = DemoScript(
        id = "unclear-role",
        title = "Роль неясна",
        goal = "Уточнить, кто говорит",
        approach = Approach.MI,
        lines = listOf(
            DemoLine(
                SpeakerRole.UNCLEAR,
                "Мне трудно понять, с чего начать этот разговор.",
            ),
        ),
    )

    val thinContext = DemoScript(
        id = "thin-context",
        title = "Мало контекста",
        goal = "",
        approach = Approach.AUTO,
        lines = listOf(
            DemoLine(SpeakerRole.CLIENT, "Ну вот."),
        ),
    )

    val all: List<DemoScript> = listOf(
        ambivalence,
        forecast,
        avoidance,
        safety,
        unclear,
        thinContext,
    )
}
