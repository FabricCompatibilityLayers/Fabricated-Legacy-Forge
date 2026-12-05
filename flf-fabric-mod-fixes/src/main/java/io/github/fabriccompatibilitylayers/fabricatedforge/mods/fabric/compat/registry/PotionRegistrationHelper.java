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
import net.minecraft.src.NBTTagCompound;
import net.minecraft.src.Potion;
import net.ornithemc.osl.core.api.util.NamespacedIdentifier;
import net.ornithemc.osl.core.api.util.NamespacedIdentifiers;
import net.ornithemc.osl.effects.api.StatusEffectRegistry;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class PotionRegistrationHelper {
    public static boolean ready = false;
    private static final Map<String, Multiset<String>> modOrdinals = Maps.newHashMap();

    private static final Map<Potion, String> potionIdentifiers = Maps.newHashMap();
    private static boolean identifiersSanitized = false;

    public static void registerPotion(Potion potion) {
        String modId = IdUtils.getModId();
        String potionClass = MappingsHelper.unmapClass(potion.getClass().getName()).toLowerCase(Locale.ENGLISH);

        if (!modOrdinals.containsKey(modId)) {
            modOrdinals.put(modId, HashMultiset.create());
        }

        int ordinal = modOrdinals.getOrDefault(modId, HashMultiset.create()).add(potionClass, 1);

        String potionIdentifier = modId + ":" + potionClass + "_" + ordinal;
        potionIdentifiers.put(potion, potionIdentifier);

        if (FabricLoader.getInstance().isModLoaded("osl-biomes")) {
            NamespacedIdentifier identifier = NamespacedIdentifiers.parse(potionIdentifier);
            StatusEffectRegistry.register(identifier, potion);
        }
    }


    public static String getId(Potion potion) {
        return potionIdentifiers.get(potion);
    }

    public static void sanitize() {
        if (identifiersSanitized) return;

        identifiersSanitized = true;

        Set<Potion> potions = Sets.newHashSet(Potion.potionTypes);

        potionIdentifiers.entrySet().removeIf(entry -> !potions.contains(entry.getKey()));
    }

    public static void write(NBTTagCompound nbt) {
        sanitize();

        for (Map.Entry<Potion, String> entry : potionIdentifiers.entrySet()) {
            if (entry.getKey() == null || entry.getKey().id == 0 || entry.getValue() == null || entry.getValue().isEmpty()) continue;

            nbt.setInteger(entry.getValue(), entry.getKey().id);
        }
    }
}
