/**
 * Copyright (C) 2026 Fabric Compatibility Layer Team
 *
 * Licensed under the Open Software License version 3.0
 */
package io.github.fabriccompatibilitylayers.fabricatedforge.extension.client;

import net.minecraft.src.Tessellator;

public interface GuiSlotExtension {
    default void drawContainerBackground(Tessellator tess) {
        throw new UnsupportedOperationException("This method is not implemented");
    }
}
