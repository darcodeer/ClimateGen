package me.darcode.climategen.nms;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;

import java.util.Map;

public final class GLDensityGraphRewriter implements DensityFunction.Visitor {

    private final Map<ResourceKey<DensityFunction>, DensityFunction> replacements;

    public GLDensityGraphRewriter(
            Map<ResourceKey<DensityFunction>, DensityFunction> replacements
    ) {
        this.replacements = Map.copyOf(replacements);
    }

    public NoiseRouter rewrite(NoiseRouter router) {
        return router.mapAll(this);
    }

    @Override
    public DensityFunction apply(DensityFunction function) {
        if (!(function instanceof DensityFunctions.HolderHolder holderHolder)) {
            return function;
        }

        Holder<DensityFunction> holder = holderHolder.function();

        for (Map.Entry<ResourceKey<DensityFunction>, DensityFunction> entry : replacements.entrySet()) {
            if (holder.is(entry.getKey())) {
                return entry.getValue();
            }
        }

        return function;
    }
}
