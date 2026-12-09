package app.chargebeep;

import java.util.Locale;

/** The sums: when a 10% step is crossed, how fast the phone is charging, and the sentence that is spoken. No Android code, so it can be tested. */
final class Rate {
    private long startTime = -1;
    private int startLevel = -1;
    private long lastTime = -1;
    private int lastLevel = -1;

    /** Forget the samples (the charger was plugged in or out). */
    void reset() {
        startTime = lastTime = -1;
        startLevel = lastLevel = -1;
    }

    /** A new battery reading. Keeps the first and the latest reading where the level changed, over at most the last 30 minutes. */
    void add(long timeMs, int level) {
        if (startTime < 0) {
            startTime = lastTime = timeMs;
            startLevel = lastLevel = level;
            return;
        }
        if (level != lastLevel) {
            lastTime = timeMs;
            lastLevel = level;
        }
        if (lastTime - startTime > 30 * 60_000L && lastLevel != startLevel) {      // slide the window: keep the rate up to date
            long span = lastTime - startTime;
            double perMs = (lastLevel - startLevel) / (double) span;
            startTime = lastTime - 30 * 60_000L;
            startLevel = (int) Math.round(lastLevel - perMs * 30 * 60_000L);
        }
    }

    /** Percent gained (positive) or lost (negative) per minute, or NaN until the level has changed by 1% over at least a minute. */
    double percentPerMinute() {
        if (startTime < 0 || lastLevel == startLevel) return Double.NaN;
        double minutes = (lastTime - startTime) / 60_000.0;
        if (minutes < 1) return Double.NaN;
        return (lastLevel - startLevel) / minutes;
    }

    /** True when charging moved the level up to or past a multiple of 10 (for example 49 to 50). */
    static boolean crossedUp(int oldLevel, int newLevel) {
        return oldLevel >= 0 && newLevel > oldLevel && newLevel / 10 > oldLevel / 10;
    }

    /** True when the level fell to or past a multiple of 10 (for example 51 to 50). */
    static boolean crossedDown(int oldLevel, int newLevel) {
        return oldLevel >= 0 && newLevel < oldLevel && (oldLevel - 1) / 10 > (newLevel - 1) / 10;
    }

    /** Charging power in watts from the battery current and voltage, or NaN when the phone does not report them. */
    static double watts(int currentNow, int voltageMv) {
        if (currentNow == Integer.MIN_VALUE || currentNow == 0 || voltageMv <= 0) return Double.NaN;
        double amps = Math.abs(currentNow) < 10_000 ? Math.abs(currentNow) / 1000.0 : Math.abs(currentNow) / 1_000_000.0;   // some phones give mA, most give µA
        return amps * voltageMv / 1000.0;
    }

    static String speed(double watts, double ppm) {
        if (!Double.isNaN(watts)) return watts >= 15 ? "Fast charging" : watts >= 7.5 ? "Normal charging" : "Slow charging";
        if (!Double.isNaN(ppm)) return ppm >= 1.2 ? "Fast charging" : ppm >= 0.5 ? "Normal charging" : "Slow charging";
        return "Charging";
    }

    static String duration(double minutes) {
        long m = Math.max(1, Math.round(minutes));
        if (m < 60) return m + (m == 1 ? " minute" : " minutes");
        long h = m / 60, r = m % 60;
        String hs = h + (h == 1 ? " hour" : " hours");
        return r == 0 ? hs : hs + " " + r + (r == 1 ? " minute" : " minutes");
    }

    static String plug(int plugged) {
        switch (plugged) {
            case 1: return "mains charger";
            case 2: return "USB";
            case 4: return "wireless charger";
            case 8: return "dock";
            default: return "charger";
        }
    }

    /** What is said while charging, for example "Fast charging, 50 percent, at 18 watts. Gaining 1.3 percent a minute. Full in about 38 minutes." */
    static String charging(int level, double watts, double ppm) {
        if (level >= 100) return "Fully charged, 100 percent.";
        StringBuilder b = new StringBuilder(speed(watts, ppm)).append(", ").append(level).append(" percent");
        if (!Double.isNaN(watts)) b.append(", at ").append(String.format(Locale.UK, watts < 10 ? "%.1f" : "%.0f", watts)).append(" watts");
        b.append('.');
        if (!Double.isNaN(ppm) && ppm > 0) {
            b.append(" Gaining ").append(String.format(Locale.UK, "%.1f", ppm)).append(" percent a minute.");
            b.append(" Full in about ").append(duration((100 - level) / ppm)).append('.');
        }
        return b.toString();
    }

    /** What is said on battery, for example "On battery, 40 percent. About 6 hours left." */
    static String discharging(int level, double ppm) {
        StringBuilder b = new StringBuilder("On battery, ").append(level).append(" percent.");
        if (!Double.isNaN(ppm) && ppm < 0) b.append(" About ").append(duration(level / -ppm)).append(" left.");
        return b.toString();
    }
}
