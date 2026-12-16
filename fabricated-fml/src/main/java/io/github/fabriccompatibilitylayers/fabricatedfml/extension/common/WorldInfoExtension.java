/**
 * Copyright (C) 2025 Fabric Compatibility Layer Team
 *
 * Licensed under the Open Software License version 3.0
 */
package io.github.fabriccompatibilitylayers.fabricatedfml.extension.common;

import net.minecraft.src.NBTBase;

import java.util.Map;

public interface WorldInfoExtension {
    default void setAdditionalProperties(Map<String, NBTBase> additionalProperties) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default NBTBase getAdditionalProperty(String additionalProperty) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }
}
