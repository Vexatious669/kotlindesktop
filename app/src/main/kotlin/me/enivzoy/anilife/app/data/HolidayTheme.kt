package me.enivzoy.anilife.app.data

import java.time.LocalDate
import me.enivzoy.anilife.app.ui.UiLanguage

data class HolidayThemeSnapshot(
    val endDate: LocalDate,
    val previousCss: String,
    val previousLanguage: UiLanguage,
    val appliedCss: String,
    val restoreCss: Boolean = true,
    val restoreLanguage: Boolean = true,
)

internal fun AppSettings.restoreExpiredHoliday(today: LocalDate): AppSettings {
    val snapshot = holidayTheme ?: return this
    if (!today.isAfter(snapshot.endDate)) return this
    return copy(
        themeCss = if (snapshot.restoreCss && themeCss == snapshot.appliedCss) snapshot.previousCss else themeCss,
        uiLanguage = if (snapshot.restoreLanguage && uiLanguage == UiLanguage.SIMPLIFIED_CHINESE) snapshot.previousLanguage else uiLanguage,
        holidayTheme = null,
    )
}

internal fun AppSettings.applyChineseNewYear(css: String, endDate: LocalDate, today: LocalDate): AppSettings {
    require(!today.isAfter(endDate)) { "The scheduled holiday has ended. Load the preset again." }
    val current = restoreExpiredHoliday(today)
    val old = current.holidayTheme
    val snapshot = HolidayThemeSnapshot(
        endDate = endDate,
        previousCss = if (old?.restoreCss == true) old.previousCss else current.themeCss,
        previousLanguage = if (old?.restoreLanguage == true) old.previousLanguage else current.uiLanguage,
        appliedCss = css,
    )
    return current.copy(themeCss = css, uiLanguage = UiLanguage.SIMPLIFIED_CHINESE, holidayTheme = snapshot)
}

internal fun AppSettings.chooseTheme(css: String): AppSettings = copy(
    themeCss = css,
    holidayTheme = holidayTheme?.copy(restoreCss = false),
)

internal fun AppSettings.chooseUiLanguage(language: UiLanguage): AppSettings = copy(
    uiLanguage = language,
    holidayTheme = holidayTheme?.copy(restoreLanguage = false),
)

internal fun preserveHolidayOverrides(before: AppSettings, after: AppSettings): AppSettings {
    val snapshot = before.holidayTheme ?: return after
    if (after.holidayTheme != snapshot) return after
    return after.copy(holidayTheme = snapshot.copy(
        restoreCss = snapshot.restoreCss && before.themeCss == after.themeCss,
        restoreLanguage = snapshot.restoreLanguage && before.uiLanguage == after.uiLanguage,
    ))
}