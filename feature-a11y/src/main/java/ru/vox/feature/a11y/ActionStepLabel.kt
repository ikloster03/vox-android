package ru.vox.feature.a11y

/**
 * Short Russian labels for a11y-driven overlay steps (no pkg=/coords).
 */
object ActionStepLabel {
    fun click(spokenOrDesc: String?): String {
        val name = spokenOrDesc
            ?.trim()
            ?.replace(Regex("""\s+"""), " ")
            ?.take(40)
            .orEmpty()
        return if (name.isBlank()) "Нажимаю на элемент" else "Нажимаю $name"
    }

    fun scroll(): String = "Прокручиваю экран"
}
