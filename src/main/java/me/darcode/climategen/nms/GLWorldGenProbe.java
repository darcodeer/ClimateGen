package me.darcode.climategen.nms;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

final class GLWorldGenProbe {

    private final AtomicLong continentalnessCalls = new AtomicLong();
    private final AtomicReference<Sample> lastSample = new AtomicReference<>();
    private volatile boolean enabled = true;

    void record(int x, int z, double vanillaValue, double finalValue) {
        if (!enabled) {
            return;
        }

        continentalnessCalls.incrementAndGet();
        lastSample.set(new Sample(x, z, vanillaValue, finalValue));
    }

    long continentalnessCalls() {
        return continentalnessCalls.get();
    }

    Sample lastSample() {
        return lastSample.get();
    }

    void freeze() {
        enabled = false;
    }

    record Sample(
            int x,
            int z,
            double vanillaValue,
            double finalValue
    ) {
    }
}
