package com.urraihanx.onevpn.system

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.urraihanx.onevpn.data.AppLanguage

/** Per-app language through AppCompat. Android 13+ keeps it in system settings, older versions in AppCompat's store. */
object Language {
    fun apply(language: AppLanguage) {
        val wanted = LocaleListCompat.forLanguageTags(language.tag)
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != wanted.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(wanted)
        }
    }
}
