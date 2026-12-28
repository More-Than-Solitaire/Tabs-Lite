package com.gbros.tabslite.data

import com.gbros.tabslite.data.tab.TabSettings
import com.gbros.tabslite.utilities.AppLog
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** The `settings` section of a backup file (`BACKUP_FORMAT.md`): writes the user's settings and puts them back */
class SettingsBackup(
    /** The settings for every tab, whose setters check what's restored */
    private val settings: SettingsRepository,
    /** The settings of single tabs */
    private val tabs: TabRepository,
    /** The signed in account, which some settings need */
    private val account: AccountRepository,
) {
    /** The settings to put in a backup; ones the user hasn't chosen and that have no fixed default are left out */
    suspend fun export(): JsonObject {
        val current = settings.current()
        val tabSettings = tabs.allTabSettings().mapNotNull { tab -> tab.toJson()?.let { tab.tabId to it } }
        return buildJsonObject {
            PortableSettings.ALL.forEach { setting -> setting.export(current)?.let { put(setting.name, it) } }
            if (tabSettings.isNotEmpty()) put(TABS, JsonObject(tabSettings.toMap()))
        }
    }

    /**
     * Saves the settings in [backup], leaving those it doesn't have or that can't be read as they are. Returns whether
     * some weren't saved because they need Tabs Lite Pro.
     */
    suspend fun restore(backup: JsonObject): Boolean {
        val signedIn = account.awaitSignedInAndPro().first
        val isPlus = account.isPlus.first()
        // not all { }, which would stop at the first one that needs Pro
        val needingPro = PortableSettings.ALL.count { setting ->
            val element = backup[setting.name] ?: return@count false
            setting.restore(element, settings, isPlus = isPlus, signedIn = signedIn) == PortableSetting.Outcome.NeedsPro
        }
        (backup[TABS] as? JsonObject)?.forEach { (tabId, element) -> restoreTab(tabId, element) }
        return needingPro > 0 && account.proAvailable
    }

    /** Saves the text size and autoscroll speed in [element] for the tab, skipping one that's missing or out of range */
    private suspend fun restoreTab(tabId: String, element: JsonElement) {
        if (tabId.isBlank() || element !is JsonObject) return
        element[TAB_TEXT_SIZE]?.toFloatIn(TabSettings.FONT_SIZES_SP)?.let { tabs.saveFontSize(tabId, it) }
        element[TAB_AUTOSCROLL_SPEED]?.toFloatIn(0f..1f)?.let { tabs.saveAutoscrollPosition(tabId, it) }
    }

    /** What's saved for this tab, or null if nothing is */
    private fun TabSettings.toJson(): JsonObject? = buildJsonObject {
        fontSizeSp?.let { put(TAB_TEXT_SIZE, JsonPrimitive(it)) }
        autoscrollSliderPosition?.let { put(TAB_AUTOSCROLL_SPEED, JsonPrimitive(it)) }
    }.ifEmpty { null }

    companion object {
        /** The settings of single tabs, by tab ID */
        private const val TABS = "tabs"
        /** A tab's text size, in sp */
        private const val TAB_TEXT_SIZE = "textSize"
        /** A tab's autoscroll speed, from 0 to 1 */
        private const val TAB_AUTOSCROLL_SPEED = "autoscrollSpeed"

        /** Whether [settings] has any setting this version knows, so it's worth asking whether to restore them */
        fun hasSettings(settings: JsonObject): Boolean = TABS in settings || PortableSettings.ALL.any { it.name in settings }
    }
}

/** A setting that goes in backup files. [T] is its type in the app, compared with `==`. */
internal class PortableSetting<T : Any>(
    /** Its key in the file, which can never change or be used for something else */
    val name: String,
    /** Its value in the file, or null to leave it out */
    val export: (Settings) -> JsonElement?,
    /** The value to save, or null if it isn't valid; the settings are the ones on this device now */
    private val parse: (JsonElement, Settings) -> T?,
    /** The part of a value that someone without Tabs Lite Pro can choose, or null if none of it is */
    private val withoutPro: (T) -> T? = { it },
    /** Whether a value can only be chosen while signed in */
    private val needsAccount: (T) -> Boolean = { false },
    /** Saves a value, as changing the setting by hand does */
    private val save: suspend SettingsRepository.(T) -> Unit,
) {
    /** What [restore] did */
    enum class Outcome {
        /** The value is saved, or was the device's already */
        Restored,
        /** The value isn't valid, or needs an account, so the device's is kept */
        Skipped,
        /** All or part of the value needs Tabs Lite Pro, so that part of the device's is kept */
        NeedsPro,
    }

    /** Saves the value in [element] if it's valid and this user could choose it by hand */
    suspend fun restore(element: JsonElement, settings: SettingsRepository, isPlus: Boolean, signedIn: Boolean): Outcome {
        val current = settings.current()
        val value = parse(element, current)
        if (value == null) {
            AppLog.w(TAG, "Skipping $name in the backup, whose value can't be used")
            return Outcome.Skipped
        }
        if (value == export(current)?.let { parse(it, current) }) return Outcome.Restored
        if (needsAccount(value) && !signedIn) return Outcome.Skipped

        val allowed = if (isPlus) value else withoutPro(value)
        if (allowed != null) settings.save(allowed)
        return if (allowed == value) Outcome.Restored else Outcome.NeedsPro
    }

    private companion object {
        /** Log tag */
        const val TAG = "tabslite.SettingsBackup"
    }
}

/** This number if it's in [range], or null */
internal fun JsonElement.toFloatIn(range: ClosedFloatingPointRange<Float>): Float? =
    (this as? JsonPrimitive)?.content?.toFloatOrNull()?.takeIf { it in range }
