/**
 * Copyright (C) 2025 Fabric Compatibility Layer Team
 *
 * Licensed under the Open Software License version 3.0
 */
package io.github.fabriccompatibilitylayers.fabricatedfml.extension.common;

import net.minecraft.src.BiomeGenBase;
import net.minecraft.src.IChunkProvider;
import net.minecraft.src.World;
import net.minecraft.src.WorldChunkManager;

import java.util.Random;

public interface FMLWorldTypeExtension {
    default WorldChunkManager getChunkManager(World world) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default IChunkProvider getChunkGenerator(World world, String generatorOptions) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default int getMinimumSpawnHeight(World world) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default double getHorizon(World world) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default boolean hasVoidParticles(boolean var1) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default double voidFadeMagnitude() {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default BiomeGenBase[] getBiomesForWorldType() {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default void addNewBiome(BiomeGenBase biome) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default void removeBiome(BiomeGenBase biome) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default boolean handleSlimeSpawnReduction(Random random, World world) {
        throw new UnsupportedOperationException("This method is not implemented.");
    }

    default void onGUICreateWorldPress() {
        throw new UnsupportedOperationException("This method is not implemented.");
    }
}
