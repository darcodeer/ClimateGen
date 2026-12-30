package me.darcode.climategen.nms;

import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseRouterData;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

final class GLNoiseRouterDataBridge extends NoiseRouterData {

    private GLNoiseRouterDataBridge() {
    }

    static NoiseRouter createOverworld(
            HolderGetter<DensityFunction> densityFunctions,
            HolderGetter<NormalNoise.NoiseParameters> noises
    ) {
        return overworld(
                densityFunctions,
                noises,
                false,
                false
        );
    }
}
