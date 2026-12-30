package com.mininator.cosmyx;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.resource.language.I18n;

/**
 * Les emplacements du corps. "id" est aussi le nom du dossier dans .minecraft/cosmetics/.
 * Le pivot est celui de la partie du corps dans le modele du joueur (en pixels) : on le retire au rendu
 * pour qu'un cosmetique se modelise dans Blockbench aux vraies coordonnees du joueur.
 */
public enum CosmeticSlot {
	HEAD("head", 0f, 0f, 0f),
	TORSO("torso", 0f, 0f, 0f),
	LEFT_ARM("left_arm", 5f, 2f, 0f),
	RIGHT_ARM("right_arm", -5f, 2f, 0f),
	LEFT_LEG("left_leg", 1.9f, 12f, 0f),
	RIGHT_LEG("right_leg", -1.9f, 12f, 0f);

	public final String id;
	public final float pivotX, pivotY, pivotZ;

	CosmeticSlot(String id, float pivotX, float pivotY, float pivotZ) {
		this.id = id;
		this.pivotX = pivotX;
		this.pivotY = pivotY;
		this.pivotZ = pivotZ;
	}

	/** Nom affiche, dans la langue du jeu. */
	public String label() {
		return I18n.translate("cosmyx.slot." + id);
	}

	/** La partie du modele du joueur a laquelle ce cosmetique est accroche. */
	public ModelPart part(PlayerEntityModel model) {
		return switch (this) {
			case HEAD -> model.head;
			case TORSO -> model.body;
			case LEFT_ARM -> model.leftArm;
			case RIGHT_ARM -> model.rightArm;
			case LEFT_LEG -> model.leftLeg;
			case RIGHT_LEG -> model.rightLeg;
		};
	}

	public static CosmeticSlot byId(String id) {
		for (CosmeticSlot s : values()) {
			if (s.id.equalsIgnoreCase(id)) return s;
		}
		return null;
	}
}
