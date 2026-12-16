/**
 * Copyright (C) 2025 Fabric Compatibility Layer Team
 *
 * Licensed under the Open Software License version 3.0
 */
package io.github.fabriccompatibilitylayers.fabricatedfml.extension.common;

public interface MapDataExtension {
    default int getDimensionId() {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default void setDimensionId(int dimensionId) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }
}
