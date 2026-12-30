package me.darcode.climategen.nms;

import me.darcode.climategen.island.GLContinentalnessPolicy;
import me.darcode.climategen.island.GLIslandField;
import me.darcode.climategen.island.GLIslandSample;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

public final class GLIslandContinentalnessDensity implements DensityFunction.SimpleFunction {

    private final DensityFunction vanillaContinents;
    private final GLIslandField islandField;
    private final long seed;
    private final GLWorldGenProbe probe;

    public GLIslandContinentalnessDensity(
            DensityFunction vanillaContinents,
            GLIslandField islandField,
            long seed,
            GLWorldGenProbe probe
    ) {
        this.vanillaContinents = vanillaContinents;
        this.islandField = islandField;
        this.seed = seed;
        this.probe = probe;
    }

    @Override
    public double compute(FunctionContext context) {
        double vanilla = vanillaContinents.compute(context);
        GLIslandSample island = islandField.sample(
                seed,
                context.blockX(),
                context.blockZ()
        );

        double result = GLContinentalnessPolicy.apply(
                vanilla,
                island.signedCoastDistance()
        );

        probe.record(
                context.blockX(),
                context.blockZ(),
                vanilla,
                result
        );

        return result;
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        DensityFunction mappedVanilla = vanillaContinents.mapAll(visitor);

        return visitor.apply(
                new GLIslandContinentalnessDensity(
                        mappedVanilla,
                        islandField,
                        seed,
                        probe
                )
        );
    }

    @Override
    public double minValue() {
        return Math.min(-1.0, vanillaContinents.minValue());
    }

    @Override
    public double maxValue() {
        return vanillaContinents.maxValue();
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return DensityFunctions.constant(0.0).codec();
    }
}
