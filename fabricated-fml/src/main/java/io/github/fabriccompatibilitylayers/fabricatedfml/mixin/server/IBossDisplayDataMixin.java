/**
 * Copyright (C) 2026 Fabric Compatibility Layer Team
 *
 * Licensed under the Open Software License version 3.0
 */
package io.github.fabriccompatibilitylayers.fabricatedfml.mixin.server;

import io.github.fabriccompatibilitylayers.fabricatedfml.utils.ServerImplementation;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.src.IBossDisplayData;
import org.spongepowered.asm.mixin.Mixin;

@Environment(EnvType.SERVER)
@Mixin(IBossDisplayData.class)
public interface IBossDisplayDataMixin {
    @ServerImplementation(value = "net/minecraft/src/IBossDisplayData.func_70667_aM()I", modid = "fabricated-fml")
    int getMaxHealth();
    @ServerImplementation(value = "net/minecraft/src/IBossDisplayData.func_70968_i()I", modid = "fabricated-fml")
    int getDragonHealth();
    @ServerImplementation(value = "net/minecraft/src/IBossDisplayData.func_70023_ak()Ljava/lang/String;", modid = "fabricated-fml")
    String getEntityName();
}
