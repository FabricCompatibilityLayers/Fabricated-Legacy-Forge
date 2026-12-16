/**
 * Copyright (C) 2025 Fabric Compatibility Layer Team
 *
 * Licensed under the Open Software License version 3.0
 */
package io.github.fabriccompatibilitylayers.fabricatedfml.extension.client;

import cpw.mods.fml.client.ITextureFX;

import java.util.logging.Logger;

public interface IFMLTextureFXExtension extends ITextureFX {
    default void setup() {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default int getTileSizeBase() {
        throw new UnsupportedOperationException("This method is not implemented.");
    }
    default int getTileSizeMask() {
        throw new UnsupportedOperationException("This method is not implemented.");
    }
    default int getTileSizeSquare() {
        throw new UnsupportedOperationException("This method is not implemented.");
    }
    default int getTileSizeSquareMask() {
        throw new UnsupportedOperationException("This method is not implemented.");
    }
    default Logger getLogger() {
        throw new UnsupportedOperationException("This method is not implemented.");
    }
}
