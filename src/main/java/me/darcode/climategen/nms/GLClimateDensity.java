package me.darcode.climategen.nms;

import me.darcode.climategen.island.GLClimateField;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

public final class GLClimateDensity implements DensityFunction.SimpleFunction {

    public enum Axis {
        TEMPERATURE,
        HUMIDITY
    }

    private final GLClimateField climateField;
    private final long seed;
    private final Axis axis;

    public GLClimateDensity(
            GLClimateField climateField,
            long seed,
            Axis axis
    ) {
        this.climateField = climateField;
        this.seed = seed;
        this.axis = axis;
    }

    @Override
    public double compute(FunctionContext context) {
        return switch (axis) {
            case TEMPERATURE -> climateField.temperature(
                    seed,
                    context.blockX(),
                    context.blockZ()
            );
            case HUMIDITY -> climateField.humidity(
                    seed,
                    context.blockX(),
                    context.blockZ()
            );
        };
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(this);
    }

    @Override
    public double minValue() {
        return -1.0;
    }

    @Override
    public double maxValue() {
        return 1.0;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return DensityFunctions.constant(0.0).codec();
    }
}
