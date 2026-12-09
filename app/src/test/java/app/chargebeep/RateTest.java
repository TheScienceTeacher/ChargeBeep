package app.chargebeep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RateTest {
    @Test
    public void spotsEveryTenPercentStep() {
        assertTrue(Rate.crossedUp(49, 50));
        assertTrue(Rate.crossedUp(98, 100));
        assertTrue(Rate.crossedUp(47, 52));
        assertFalse(Rate.crossedUp(50, 51));
        assertFalse(Rate.crossedUp(-1, 50));
        assertTrue(Rate.crossedDown(51, 50));
        assertFalse(Rate.crossedDown(50, 49));
        assertTrue(Rate.crossedDown(11, 9));
    }

    @Test
    public void worksOutTheRate() {
        Rate r = new Rate();
        r.add(0, 40);
        assertTrue(Double.isNaN(r.percentPerMinute()));
        r.add(60_000, 41);
        r.add(10 * 60_000, 50);
        assertEquals(1.0, r.percentPerMinute(), 1e-9);
        assertEquals(18.0, Rate.watts(-4_000_000, 4500), 1e-9);
        assertEquals(9.0, Rate.watts(2000, 4500), 1e-9);
        assertTrue(Double.isNaN(Rate.watts(Integer.MIN_VALUE, 4000)));
    }

    @Test
    public void saysItInPlainWords() {
        assertEquals("Fast charging, 50 percent, at 18 watts. Gaining 1.0 percent a minute. Full in about 50 minutes.", Rate.charging(50, 18, 1.0));
        assertEquals("Slow charging, 20 percent, at 4.5 watts. Gaining 0.2 percent a minute. Full in about 6 hours 40 minutes.", Rate.charging(20, 4.5, 0.2));
        assertEquals("Charging, 30 percent.", Rate.charging(30, Double.NaN, Double.NaN));
        assertEquals("Fully charged, 100 percent.", Rate.charging(100, 10, 1));
        assertEquals("On battery, 40 percent. About 4 hours left.", Rate.discharging(40, -1 / 6.0));
        assertEquals("1 hour", Rate.duration(60));
    }
}
