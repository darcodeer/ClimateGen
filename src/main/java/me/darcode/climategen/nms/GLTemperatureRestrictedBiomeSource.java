package me.darcode.climategen.nms;

import com.mojang.serialization.MapCodec;
import me.darcode.climategen.island.GLTemperatureBand;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;

import java.util.stream.Stream;

/**
 * Keeps vanilla MultiNoise selection, but enforces climate-only cave biomes.
 */
public final class GLTemperatureRestrictedBiomeSource extends BiomeSource {

    private final BiomeSource primarySource;
    private final BiomeSource noLushCavesSource;
    private final MapCodec<GLTemperatureRestrictedBiomeSource> codec = MapCodec.unit(this);

    public GLTemperatureRestrictedBiomeSource(
            BiomeSource primarySource,
            BiomeSource noLushCavesSource
    ) {
        this.primarySource = primarySource;
        this.noLushCavesSource = noLushCavesSource;
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return codec;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return primarySource.possibleBiomes().stream();
    }

    @Override
    public Holder<Biome> getNoiseBiome(
            int quartX,
            int quartY,
            int quartZ,
            Climate.Sampler sampler
    ) {
        Holder<Biome> selected = primarySource.getNoiseBiome(
                quartX,
                quartY,
                quartZ,
                sampler
        );

        if (!selected.is(Biomes.LUSH_CAVES)) {
            return selected;
        }

        Climate.TargetPoint target = sampler.sample(quartX, quartY, quartZ);
        double temperature = Climate.unquantizeCoord(target.temperature());

        if (GLTemperatureBand.fromVanillaTemperature(temperature).allowsLushCaves()) {
            return selected;
        }

        return noLushCavesSource.getNoiseBiome(
                quartX,
                quartY,
                quartZ,
                sampler
        );
    }
}
