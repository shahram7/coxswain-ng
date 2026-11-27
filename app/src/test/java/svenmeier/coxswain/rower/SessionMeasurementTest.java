package svenmeier.coxswain.rower;

import org.junit.Test;

import svenmeier.coxswain.gym.Measurement;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The AquaRower / FluidRower family starts its counters at non-zero values and
 * does not support the FTMS control point. These tests use values from a real
 * trace (issue #144) to verify that a workout still starts at zero.
 */
public class SessionMeasurementTest {

    private SessionMeasurement session() {
        Measurement measurement = new Measurement();
        SessionMeasurement session = new SessionMeasurement(measurement, null);
        session.reset();
        return session;
    }

    @Test
    public void startsAtZeroForNonZeroDeviceCounters() {
        SessionMeasurement session = session();

        // 85 0A 01 00 00 00 00 00 00 00
        session.setDistance(1);
        session.setDuration(0);
        assertEquals(0, session.getDistance());
        assertEquals(0, session.getDuration());
        assertFalse(session.anyTargetValue());

        // 85 0A 02 ...
        session.setDistance(2);
        assertEquals(1, session.getDistance());
        assertTrue(session.anyTargetValue());

        // 85 0A 03 00 00 01 ...
        session.setDistance(3);
        session.setDuration(1);
        assertEquals(2, session.getDistance());
        assertEquals(1, session.getDuration());
    }

    @Test
    public void startsAtZeroWhenDeviceWasAlreadyUsed() {
        SessionMeasurement session = session();

        session.setDistance(1234);
        session.setDuration(3600);
        session.setStrokes(120);
        session.setEnergy(42);

        assertEquals(0, session.getDistance());
        assertEquals(0, session.getDuration());
        assertEquals(0, session.getStrokes());
        assertEquals(0, session.getEnergy());

        session.setDistance(1235);
        session.setDuration(3601);
        session.setStrokes(121);
        session.setEnergy(43);

        assertEquals(1, session.getDistance());
        assertEquals(1, session.getDuration());
        assertEquals(1, session.getStrokes());
        assertEquals(1, session.getEnergy());
    }

    @Test
    public void continuesWhenDeviceCounterIsReset() {
        SessionMeasurement session = session();

        session.setDistance(10);
        session.setDistance(11);
        session.setDuration(100);
        session.setDuration(101);
        assertEquals(1, session.getDistance());
        assertEquals(1, session.getDuration());

        // console was reset during the workout
        session.setDistance(0);
        session.setDuration(0);
        assertEquals(1, session.getDistance());
        assertEquals(1, session.getDuration());

        session.setDistance(1);
        session.setDuration(1);
        assertEquals(2, session.getDistance());
        assertEquals(2, session.getDuration());
    }

    @Test
    public void ignoresImplausibleTimeJump() {
        SessionMeasurement session = session();

        session.setDuration(0);
        session.setDuration(100);

        assertEquals(1, session.getDuration());
    }

    @Test
    public void resetStartsANewBaseline() {
        SessionMeasurement session = session();

        session.setDistance(10);
        session.setDistance(11);
        assertEquals(1, session.getDistance());

        session.reset();

        session.setDistance(500);
        assertEquals(0, session.getDistance());

        session.setDistance(501);
        assertEquals(1, session.getDistance());
    }
}
