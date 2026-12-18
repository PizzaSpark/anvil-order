package dev.anvilorder.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.anvilorder.gui.SettingsScreen;

/** Mod Menu's "Configure" button opens our settings. Only loaded when Mod Menu is installed. */
public class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<SettingsScreen> getModConfigScreenFactory() {
		return SettingsScreen::new;
	}
}
