package me.darcode.climategen.biome;

import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeParameterPoint;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.WorldInfo;

import java.util.List;

public final class GLVanillaBiomeProvider extends BiomeProvider {

    @Override
    public Biome getBiome(WorldInfo worldInfo, int x, int y, int z) {
        return worldInfo.vanillaBiomeProvider().getBiome(worldInfo, x, y, z);
    }

    @Override
    public Biome getBiome(
            WorldInfo worldInfo,
            int x,
            int y,
            int z,
            BiomeParameterPoint biomeParameterPoint
    ) {
        return worldInfo.vanillaBiomeProvider().getBiome(
                worldInfo,
                x,
                y,
                z,
                biomeParameterPoint
        );
    }

    @Override
    public List<Biome> getBiomes(WorldInfo worldInfo) {
        return worldInfo.vanillaBiomeProvider().getBiomes(worldInfo);
    }
}
