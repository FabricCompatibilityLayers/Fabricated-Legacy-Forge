/**
 * Copyright (C) 2025 Fabric Compatibility Layer Team
 *
 * Licensed under the Open Software License version 3.0
 */
package io.github.fabriccompatibilitylayers.fabricatedfml.extension.client;

import io.github.fabriccompatibilitylayers.fabricatedfml.extension.common.NetHandlerExtension;
import net.minecraft.src.Packet131MapData;

public interface NetClientHandlerExtension extends NetHandlerExtension {
    default void fmlPacket131Callback(Packet131MapData p_72494_1_) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }
}
