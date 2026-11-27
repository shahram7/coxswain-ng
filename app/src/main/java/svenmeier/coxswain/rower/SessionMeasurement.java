/*
 * Copyright 2015 Sven Meier
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package svenmeier.coxswain.rower;

import svenmeier.coxswain.gym.Measurement;

/**
 * Converts the absolute counters of a fitness machine into workout-relative values.
 *
 * <p>Some FTMS rowers (FluidRower, Kettler AquaRower, ...) do not support the
 * FTMS control point and therefore cannot be reset by the app. Their counters may
 * already be non-zero when a workout starts. This measurement captures a baseline
 * of the first value it sees and subtracts it from all subsequent values.</p>
 */
public class SessionMeasurement extends Adjuster {

    private final Runnable onReset;

    private Integer baselineDistance;
    private Integer baselineDuration;
    private Integer baselineStrokes;
    private Integer baselineEnergy;

    private int lastRawDistance;
    private int lastRawDuration;
    private int lastRawStrokes;
    private int lastRawEnergy;

    public SessionMeasurement(Measurement measurement, Runnable onReset) {
        super(measurement);

        this.onReset = onReset;
    }

    @Override
    public void reset() {
        super.reset();

        baselineDistance = null;
        baselineDuration = null;
        baselineStrokes = null;
        baselineEnergy = null;

        lastRawDistance = 0;
        lastRawDuration = 0;
        lastRawStrokes = 0;
        lastRawEnergy = 0;

        if (onReset != null) {
            onReset.run();
        }
    }

    /**
     * A workout starts as soon as the rower reports the first relative value.
     * We intentionally do not wait for the rower to send all zeros - devices
     * without a control point never do.
     */
    @Override
    public boolean anyTargetValue() {
        return getDuration() + getDistance() + getStrokes() + getEnergy() > 0;
    }

    @Override
    public void setDistance(int raw) {
        if (baselineDistance == null) {
            baselineDistance = raw;
        }
        if (raw < lastRawDistance) {
            // counter reset or wrap - continue with the value we already have
            baselineDistance = raw - getDistance();
        }
        lastRawDistance = raw;

        super.setDistance(Math.max(0, raw - baselineDistance));
    }

    @Override
    public void setDuration(int raw) {
        if (baselineDuration == null) {
            baselineDuration = raw;
        }
        if (raw < lastRawDuration) {
            // counter reset - continue with the workout time we already have
            baselineDuration = raw - getDuration();
        }
        lastRawDuration = raw;

        int relative = Math.max(0, raw - baselineDuration);
        int current = getDuration();

        if (relative < current) {
            relative = current;
        } else if (relative - current > 60) {
            // Ignore implausible jumps (reported for some WaterRower modules).
            relative = current + 1;
        }

        super.setDuration(relative);
    }

    @Override
    public void setStrokes(int raw) {
        if (baselineStrokes == null) {
            baselineStrokes = raw;
        }
        if (raw < lastRawStrokes) {
            baselineStrokes = raw - getStrokes();
        }
        lastRawStrokes = raw;

        super.setStrokes(Math.max(0, raw - baselineStrokes));
    }

    @Override
    public void setEnergy(int raw) {
        if (baselineEnergy == null) {
            baselineEnergy = raw;
        }
        if (raw < lastRawEnergy) {
            baselineEnergy = raw - getEnergy();
        }
        lastRawEnergy = raw;

        super.setEnergy(Math.max(0, raw - baselineEnergy));
    }

    public boolean isBaselined() {
        return baselineDistance != null || baselineDuration != null
                || baselineStrokes != null || baselineEnergy != null;
    }
}
