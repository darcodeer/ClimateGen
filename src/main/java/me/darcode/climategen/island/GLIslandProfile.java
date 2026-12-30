package me.darcode.climategen.island;

final class GLIslandProfile {

    static final int SAMPLE_COUNT = 4096;
    private static final double DERIVATIVE_STEP = Math.TAU / SAMPLE_COUNT;

    private final double[] radii;

    GLIslandProfile(double[] radii) {
        this.radii = radii.clone();
    }

    double radius(double angle) {
        double normalized = (angle + Math.PI) / Math.TAU;
        normalized -= Math.floor(normalized);

        double position = normalized * SAMPLE_COUNT;
        int first = (int) position;
        int second = (first + 1) % SAMPLE_COUNT;
        double fraction = position - first;

        return radii[first] + (radii[second] - radii[first]) * fraction;
    }

    /**
     * Continuous coastline distance without rasterizing the island into a
     * coarse block grid first. The normal correction keeps the distance scale
     * close to an Euclidean signed-distance field near curved coastlines.
     */
    double signedDistance(double x, double z) {
        double distance = Math.hypot(x, z);

        if (distance == 0.0) {
            return radius(0.0);
        }

        double angle = Math.atan2(z, x);
        double coastRadius = radius(angle);

        double previousRadius = radius(angle - DERIVATIVE_STEP);
        double nextRadius = radius(angle + DERIVATIVE_STEP);
        double radiusDerivative = (nextRadius - previousRadius)
                / (2.0 * DERIVATIVE_STEP);

        double normalScale = 1.0 / Math.sqrt(
                1.0 + square(radiusDerivative / Math.max(1.0, coastRadius))
        );

        return (coastRadius - distance) * normalScale;
    }

    private double square(double value) {
        return value * value;
    }
}
