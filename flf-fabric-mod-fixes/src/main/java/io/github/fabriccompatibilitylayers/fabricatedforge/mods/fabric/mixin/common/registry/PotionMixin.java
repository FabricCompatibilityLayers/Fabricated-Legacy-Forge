/**
 * Copyright (C) 2026 Fabric Compatibility Layer Team
 *
 * Licensed under the Open Software License version 3.0
 */
package io.github.fabriccompatibilitylayers.fabricatedforge.mods.fabric.mixin.common.registry;

import io.github.fabriccompatibilitylayers.fabricatedforge.mods.fabric.IdUtils;
import io.github.fabriccompatibilitylayers.fabricatedforge.mods.fabric.compat.registry.BlockRegistrationHelper;
import io.github.fabriccompatibilitylayers.fabricatedforge.mods.fabric.compat.registry.PotionRegistrationHelper;
import net.minecraft.src.Potion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Potion.class)
public class PotionMixin {

    @Shadow
    @Final
    public int id;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void osl$registerFMLPotion(int par2, boolean par3, int par4, CallbackInfo ci) {
        if (this.id == 0) return;

        if (BlockRegistrationHelper.ready) {
            if (IdUtils.isForgeModLoading()) {
                PotionRegistrationHelper.registerPotion((Potion) (Object) this);
            }
        }
    }
}
