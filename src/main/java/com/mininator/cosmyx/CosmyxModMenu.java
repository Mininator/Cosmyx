package com.mininator.cosmyx;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Bouton "Configurer" de Mod Menu : ouvre le menu des cosmetiques. Charge seulement si Mod Menu est installe. */
public class CosmyxModMenu implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return CosmeticScreen::new;
	}
}
