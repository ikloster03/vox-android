package ru.vox.assistant.domain

/** Domain fixture without Android imports — should pass when domain is active. */
object PureDomainPolicy {
    fun confirmRequired(explicitChannel: Boolean): Boolean = !explicitChannel
}
