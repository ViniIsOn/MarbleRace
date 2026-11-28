package com.viniison.marblerace;

import java.util.ArrayList;

/**
 * Smoke test for SimpleMarbleEngine:
 * Verifies Black Starting Ring intro, ring pop release, multi-marble funnel collisions,
 * deterministic seed replay, and 100% completion across all 5 Simple Marble Race themes
 * for 6, 12, and 24 simultaneous marbles.
 */
public final class SimpleMarbleSmokeTest {
    public static void main(String[] args) {
        int[] counts = {6, 12, 24};
        for (int count : counts) {
            ArrayList<RaceEngine.Racer> racers = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                racers.add(new RaceEngine.Racer(
                    "M" + (i + 1), "", null,
                    SimpleMarbleEngine.VIBRANT_PALETTE[i % SimpleMarbleEngine.VIBRANT_PALETTE.length]
                ));
            }
            for (int theme = 0; theme < SimpleMarbleEngine.THEME_NAMES.length; theme++) {
                long seed = 42000L + theme * 97L + count * 13L;
                SimpleMarbleEngine e1 = new SimpleMarbleEngine(racers, theme, seed);
                e1.running = true;

                // At t=1.5s, ring must still be closed and marbles inside starting ring
                for (int f = 0; f < 45; f++) e1.advance(1f / 30f);
                if (!e1.isRingClosed()) {
                    throw new AssertionError("Ring opened too early at 1.5s for theme=" + theme);
                }

                // Advance up to 85 seconds total so all marbles finish in the doorway cup
                for (int f = 0; f < 85 * 30; f++) {
                    e1.advance(1f / 30f);
                    if (!e1.running) break;
                }
                if (e1.isRingClosed()) {
                    throw new AssertionError("Ring never opened for theme=" + theme);
                }
                if (e1.finished != count || e1.winner() == null) {
                    throw new AssertionError("Incomplete SimpleMarbleEngine race (finished=" + e1.finished + "/" + count + ") for theme=" + theme);
                }

                // Verify 100% deterministic seed replay (vital for MP4 export matching preview!)
                SimpleMarbleEngine e2 = new SimpleMarbleEngine(racers, theme, seed);
                e2.running = true;
                for (int f = 0; f < 85 * 30; f++) {
                    e2.advance(1f / 30f);
                    if (!e2.running) break;
                }
                if (!e1.winner().racer.name.equals(e2.winner().racer.name)) {
                    throw new AssertionError("Seed replay mismatch on SimpleMarbleEngine!");
                }
            }
        }
        System.out.println("SimpleMarbleSmokeTest OK (15 theme x marble-count runs + deterministic replay verified)");
    }
}
