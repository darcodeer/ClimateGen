package me.darcode.climategen.nms;

public record GLWorldGenStatus(
        String build,
        String generatorClass,
        boolean generatorAttached,
        long continentalnessCalls,
        int probeSurfaceY,
        int probeOceanFloorY,
        int probeX,
        int probeZ,
        double lastVanillaContinentalness,
        double lastFinalContinentalness
) {

    public boolean continentalnessActive() {
        return continentalnessCalls > 0;
    }

    public boolean oceanProbePassed() {
        return probeSurfaceY <= 70 && probeOceanFloorY < 63;
    }

    public boolean healthy() {
        return generatorAttached && continentalnessActive() && oceanProbePassed();
    }
}
