package com.mininator.cosmyx;

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.util.List;

import net.minecraft.client.model.geom.ModelPart;

/**
 * Acces par reflexion aux cubes d'un ModelPart et aux faces d'un cube (champs prives).
 * On cherche les champs par leur type, pas par leur nom, pour ne pas dependre d'un renommage.
 */
final class ModelAccess {
	private static Field cubesField;
	private static Field polygonsField;

	private ModelAccess() {
	}

	/** {premier cube, ses faces} ou null s'il n'y a pas de cube. */
	static Object[] firstCubeAndPolygons(ModelPart part) {
		try {
			if (cubesField == null) {
				for (Field f : ModelPart.class.getDeclaredFields()) {
					if (List.class.isAssignableFrom(f.getType()) && f.getGenericType() instanceof ParameterizedType pt
						&& pt.getActualTypeArguments()[0] == ModelPart.Cube.class) {
						f.setAccessible(true);
						cubesField = f;
						break;
					}
				}
			}
			if (polygonsField == null) {
				for (Field f : ModelPart.Cube.class.getDeclaredFields()) {
					if (f.getType() == ModelPart.Polygon[].class) {
						f.setAccessible(true);
						polygonsField = f;
						break;
					}
				}
			}
			if (cubesField == null || polygonsField == null) {
				CosmyxClient.LOGGER.warn("[Cosmyx] champs des cubes introuvables (UV par face ignorees)");
				return null;
			}
			List<?> cubes = (List<?>) cubesField.get(part);
			if (cubes.isEmpty()) return null;
			Object cube = cubes.get(0);
			return new Object[] {cube, polygonsField.get(cube)};
		} catch (ReflectiveOperationException e) {
			CosmyxClient.LOGGER.warn("[Cosmyx] acces aux cubes impossible", e);
			return null;
		}
	}

	static void setPolygons(Object cube, ModelPart.Polygon[] polygons) {
		try {
			polygonsField.set(cube, polygons);
		} catch (ReflectiveOperationException e) {
			CosmyxClient.LOGGER.warn("[Cosmyx] ecriture des faces impossible", e);
		}
	}
}
