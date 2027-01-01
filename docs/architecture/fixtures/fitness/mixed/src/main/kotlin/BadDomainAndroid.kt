package ru.vox.assistant.domain

import android.content.Context

/** Failing domain fixture: domain must not import Android. */
class BadDomainAndroid(private val context: Context) {
    fun ok(): Boolean = context != null
}
