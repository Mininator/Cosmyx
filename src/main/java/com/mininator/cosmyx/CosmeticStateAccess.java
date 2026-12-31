package com.mininator.cosmyx;

import java.util.UUID;

/** Interface ajoutee au AvatarRenderState pour y stocker l'UUID du joueur rendu. */
public interface CosmeticStateAccess {
	UUID cosmyx$getUuid();

	void cosmyx$setUuid(UUID uuid);
}
