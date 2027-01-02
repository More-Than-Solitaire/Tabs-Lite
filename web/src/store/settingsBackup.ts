import { DEFAULT_AUTOSCROLL_SPEED } from '../model/autoscroll';
import { exportSettings, fileTabSettings, restoreSettings, type BackupUser } from '../model/settingsBackup';
import { allTabSettings, loadPreferences, loadTabSettings, MAX_FONT_SIZE, MIN_FONT_SIZE, saveTabSettings, updatePreferences } from './settings';
import { getTunerSettings, updateTunerSettings } from './tuner';

/** This browser's settings, as the `settings` section of a backup file */
export function settingsForBackup(): Record<string, unknown> {
  return exportSettings({ preferences: loadPreferences(), tuner: getTunerSettings() }, allTabSettings(), DEFAULT_AUTOSCROLL_SPEED);
}

/** Stores the settings in the `settings` section of a backup. Returns whether some were left out because they need Tabs Lite Pro. */
export function restoreSettingsFrom(file: Record<string, unknown>, user: BackupUser): boolean {
  const current = { preferences: loadPreferences(), tuner: getTunerSettings() };
  const { settings, needPro } = restoreSettings(current, file, user);
  if (settings.preferences !== current.preferences) updatePreferences(settings.preferences);
  updateTunerSettings(() => settings.tuner);
  for (const [tabId, change] of fileTabSettings(file, MIN_FONT_SIZE, MAX_FONT_SIZE)) saveTabSettings(tabId, { ...loadTabSettings(tabId), ...change });
  return needPro;
}
