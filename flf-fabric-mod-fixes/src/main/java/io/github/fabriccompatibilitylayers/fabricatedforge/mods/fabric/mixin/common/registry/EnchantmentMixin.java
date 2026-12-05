/**
 * Copyright (C) 2026 Fabric Compatibility Layer Team
 *
 * Licensed under the Open Software License version 3.0
 */
package io.github.fabriccompatibilitylayers.fabricatedforge.mods.fabric.mixin.common.registry;

import io.github.fabriccompatibilitylayers.fabricatedforge.mods.fabric.IdUtils;
import io.github.fabriccompatibilitylayers.fabricatedforge.mods.fabric.compat.registry.BlockRegistrationHelper;
import io.github.fabriccompatibilitylayers.fabricatedforge.mods.fabric.compat.registry.EnchantmentRegistrationHelper;
import net.minecraft.src.Enchantment;
import net.minecraft.src.EnumEnchantmentType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Enchantment.class)
public class EnchantmentMixin {
    @Shadow
    @Final
    public int effectId;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void osl$registerFMLEnchantment(int par2, int par3EnumEnchantmentType, EnumEnchantmentType par3, CallbackInfo ci) {
        if (this.effectId == 0) return;

        if (BlockRegistrationHelper.ready) {
            if (IdUtils.isForgeModLoading()) {
                EnchantmentRegistrationHelper.registerEnchantment((Enchantment) (Object) this);
            }
        }
    }
}
