/**
 * Copyright (C) 2025 Fabric Compatibility Layer Team
 *
 * Licensed under the Open Software License version 3.0
 */
package io.github.fabriccompatibilitylayers.fabricatedfml.extension.common;

public interface NetLoginHandlerExtension extends NetHandlerExtension {
    default void completeConnection(String var1) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }
}
