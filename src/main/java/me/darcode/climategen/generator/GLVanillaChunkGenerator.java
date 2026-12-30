package me.darcode.climategen.generator;

import me.darcode.climategen.island.GLIslandField;
import me.darcode.climategen.island.GLIslandSample;
import me.darcode.climategen.terrain.GLCoastTerrainProfile;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.jetbrains.annotations.NotNull;

import java.util.Random;

public final class GLVanillaChunkGenerator extends ChunkGenerator {

    private static final int CHUNK_SIZE = 16;
    private static final int OCEAN_FLOOR_SEAL_DEPTH = 5;

    private final GLIslandField islandField;
    private final GLCoastTerrainProfile terrainProfile = new GLCoastTerrainProfile();

    public GLVanillaChunkGenerator(GLIslandField islandField) {
        this.islandField = islandField;
    }

    @Override
    public void generateNoise(
            @NotNull WorldInfo worldInfo,
            @NotNull Random random,
            int chunkX,
            int chunkZ,
            @NotNull ChunkData chunkData
    ) {
        long seed = worldInfo.getSeed();
        int worldStartX = chunkX << 4;
        int worldStartZ = chunkZ << 4;

        for (int localZ = 0; localZ < CHUNK_SIZE; localZ++) {
            int worldZ = worldStartZ + localZ;

            for (int localX = 0; localX < CHUNK_SIZE; localX++) {
                int worldX = worldStartX + localX;
                GLIslandSample sample = islandField.sample(seed, worldX, worldZ);

                if (!terrainProfile.shouldReshape(sample.signedCoastDistance())) {
                    continue;
                }

                reshapeColumn(chunkData, localX, localZ, sample.signedCoastDistance());
            }
        }
    }

    @Override
    public void generateSurface(
            @NotNull WorldInfo worldInfo,
            @NotNull Random random,
            int chunkX,
            int chunkZ,
            @NotNull ChunkData chunkData
    ) {
        long seed = worldInfo.getSeed();
        int worldStartX = chunkX << 4;
        int worldStartZ = chunkZ << 4;

        for (int localZ = 0; localZ < CHUNK_SIZE; localZ++) {
            int worldZ = worldStartZ + localZ;

            for (int localX = 0; localX < CHUNK_SIZE; localX++) {
                int worldX = worldStartX + localX;
                GLIslandSample sample = islandField.sample(seed, worldX, worldZ);
                int groundY = findTopGround(chunkData, localX, localZ);

                if (!terrainProfile.shouldUseBeachSurface(sample.signedCoastDistance(), groundY)) {
                    continue;
                }

                applyBeachSurface(chunkData, localX, localZ, groundY);
            }
        }
    }

    private void reshapeColumn(
            ChunkData chunkData,
            int localX,
            int localZ,
            double signedCoastDistance
    ) {
        int minHeight = chunkData.getMinHeight();
        int maxHeight = chunkData.getMaxHeight();
        int vanillaGroundY = findTopGround(chunkData, localX, localZ);
        int targetGroundY = terrainProfile.targetGroundY(signedCoastDistance, vanillaGroundY);
        targetGroundY = clamp(targetGroundY, minHeight + OCEAN_FLOOR_SEAL_DEPTH, maxHeight - 2);

        if (targetGroundY > vanillaGroundY) {
            int fillFrom = Math.max(vanillaGroundY + 1, minHeight);
            if (fillFrom <= targetGroundY) {
                chunkData.setRegion(
                        localX,
                        fillFrom,
                        localZ,
                        localX + 1,
                        targetGroundY + 1,
                        localZ + 1,
                        Material.STONE
                );
            }
        }

        sealGround(chunkData, localX, localZ, targetGroundY);

        if (targetGroundY + 1 < maxHeight) {
            chunkData.setRegion(
                    localX,
                    targetGroundY + 1,
                    localZ,
                    localX + 1,
                    maxHeight,
                    localZ + 1,
                    Material.AIR
            );
        }

        int waterTopY = Math.min(GLCoastTerrainProfile.WATER_SURFACE_Y, maxHeight - 1);
        if (targetGroundY < waterTopY) {
            chunkData.setRegion(
                    localX,
                    targetGroundY + 1,
                    localZ,
                    localX + 1,
                    waterTopY + 1,
                    localZ + 1,
                    Material.WATER
            );
        }
    }

    private void sealGround(ChunkData chunkData, int localX, int localZ, int groundY) {
        int minHeight = chunkData.getMinHeight();
        int sealBottom = Math.max(minHeight, groundY - OCEAN_FLOOR_SEAL_DEPTH + 1);

        for (int y = sealBottom; y <= groundY; y++) {
            Material material = chunkData.getType(localX, y, localZ);
            if (isAirOrFluid(material)) {
                chunkData.setBlock(localX, y, localZ, Material.STONE);
            }
        }
    }

    private void applyBeachSurface(ChunkData chunkData, int localX, int localZ, int groundY) {
        int minHeight = chunkData.getMinHeight();

        setIfGround(chunkData, localX, groundY, localZ, Material.SAND);
        setIfGround(chunkData, localX, groundY - 1, localZ, Material.SAND);
        setIfGround(chunkData, localX, groundY - 2, localZ, Material.SAND);

        if (groundY - 3 >= minHeight) {
            setIfGround(chunkData, localX, groundY - 3, localZ, Material.SANDSTONE);
        }
    }

    private void setIfGround(
            ChunkData chunkData,
            int localX,
            int y,
            int localZ,
            Material replacement
    ) {
        if (y < chunkData.getMinHeight() || y >= chunkData.getMaxHeight()) {
            return;
        }

        Material current = chunkData.getType(localX, y, localZ);
        if (!isAirOrFluid(current)) {
            chunkData.setBlock(localX, y, localZ, replacement);
        }
    }

    private int findTopGround(ChunkData chunkData, int localX, int localZ) {
        int minHeight = chunkData.getMinHeight();
        int maxHeight = chunkData.getMaxHeight();
        int candidate = clamp(
                chunkData.getHeight(HeightMap.OCEAN_FLOOR_WG, localX, localZ),
                minHeight,
                maxHeight - 1
        );

        while (candidate >= minHeight && isAirOrFluid(chunkData.getType(localX, candidate, localZ))) {
            candidate--;
        }

        return Math.max(candidate, minHeight);
    }

    private boolean isAirOrFluid(Material material) {
        return material.isAir() || material == Material.WATER || material == Material.LAVA;
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override
    public boolean shouldGenerateNoise() {
        return true;
    }

    @Override
    public boolean shouldGenerateSurface() {
        return true;
    }

    @Override
    public boolean shouldGenerateCaves() {
        return true;
    }

    @Override
    public boolean shouldGenerateDecorations() {
        return true;
    }

    @Override
    public boolean shouldGenerateMobs() {
        return true;
    }

    @Override
    public boolean shouldGenerateStructures() {
        return true;
    }
}
