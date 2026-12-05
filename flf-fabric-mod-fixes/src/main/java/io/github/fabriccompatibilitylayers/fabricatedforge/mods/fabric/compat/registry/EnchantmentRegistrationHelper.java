/**
 * Copyright (C) 2026 Fabric Compatibility Layer Team
 *
 * Licensed under the Open Software License version 3.0
 */
package io.github.fabriccompatibilitylayers.fabricatedforge.mods.fabric.compat.registry;

import com.google.common.collect.HashMultiset;
import com.google.common.collect.Maps;
import com.google.common.collect.Multiset;
import com.google.common.collect.Sets;
import io.github.fabriccompatibilitylayers.fabricatedfml.remapper.MappingsHelper;
import io.github.fabriccompatibilitylayers.fabricatedforge.mods.fabric.IdUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.src.Enchantment;
import net.minecraft.src.NBTTagCompound;
import net.ornithemc.osl.core.api.util.NamespacedIdentifier;
import net.ornithemc.osl.core.api.util.NamespacedIdentifiers;
import net.ornithemc.osl.enchantments.api.EnchantmentRegistry;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class EnchantmentRegistrationHelper {
    public static boolean ready = false;
    private static final Map<String, Multiset<String>> modOrdinals = Maps.newHashMap();

    private static final Map<Enchantment, String> enchantmentIdentifiers = Maps.newHashMap();
    private static boolean identifiersSanitized = false;

    public static void registerEnchantment(Enchantment enchantment) {
        String modId = IdUtils.getModId();
        String enchantmentClass = MappingsHelper.unmapClass(enchantment.getClass().getName()).toLowerCase(Locale.ENGLISH);

        if (!modOrdinals.containsKey(modId)) {
            modOrdinals.put(modId, HashMultiset.create());
        }

        int ordinal = modOrdinals.getOrDefault(modId, HashMultiset.create()).add(enchantmentClass, 1);

        String enchantmentIdentifier = modId + ":" + enchantmentClass + "_" + ordinal;
        enchantmentIdentifiers.put(enchantment, enchantmentIdentifier);

        if (FabricLoader.getInstance().isModLoaded("osl-biomes")) {
            NamespacedIdentifier identifier = NamespacedIdentifiers.parse(enchantmentIdentifier);
            EnchantmentRegistry.register(identifier, enchantment);
        }
    }


    public static String getId(Enchantment enchantment) {
        return enchantmentIdentifiers.get(enchantment);
    }

    public static void sanitize() {
        if (identifiersSanitized) return;

        identifiersSanitized = true;

        Set<Enchantment> enchantments = Sets.newHashSet(Enchantment.enchantmentsList);

        enchantmentIdentifiers.entrySet().removeIf(entry -> !enchantments.contains(entry.getKey()));
    }

    public static void write(NBTTagCompound nbt) {
        sanitize();

        for (Map.Entry<Enchantment, String> entry : enchantmentIdentifiers.entrySet()) {
            if (entry.getKey() == null || entry.getKey().effectId == 0 || entry.getValue() == null || entry.getValue().isEmpty()) continue;

            nbt.setInteger(entry.getValue(), entry.getKey().effectId);
        }
    }
}
