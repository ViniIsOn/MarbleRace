package com.viniison.marblerace;

import java.util.ArrayList;
import java.util.List;

/** Verifies deterministic completion and replay accuracy of MIKAN Elimination Marble Race. */
public final class MikanEliminationSmokeTest {
    private static List<RaceEngine.Racer> makeRacers(int count) {
        ArrayList<RaceEngine.Racer> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(new RaceEngine.Racer(
                "Racer " + i, "", null, RaceEngine.PALETTE[i % RaceEngine.PALETTE.length]
            ));
        }
        return list;
    }

    private static String runMatch(List<RaceEngine.Racer> entries, long seed) {
        MikanEliminationEngine engine = new MikanEliminationEngine(entries, seed);
        for (int frame = 0; frame < 180 * 30 && !engine.finished; frame++) {
            engine.advance(1f / 30f);
        }
        if (!engine.finished || engine.champion == null) {
            throw new AssertionError("MIKAN Elimination did not finish for seed=" + seed);
        }
        if (engine.dropouts.size() != entries.size() - 1) {
            throw new AssertionError("Expected " + (entries.size() - 1) + " dropouts, got " + engine.dropouts.size());
        }
        return engine.champion.racer.name;
    }

    public static void main(String[] args) {
        int checked = 0;
        for (int count : new int[]{2, 4, 6, 8}) {
            List<RaceEngine.Racer> entries = makeRacers(count);
            for (int i = 0; i < 6; i++) {
                long seed = 4100991L + count * 997L + i * 131L;
                String winA = runMatch(entries, seed);
                String winB = runMatch(entries, seed);
                if (!winA.equals(winB)) {
                    throw new AssertionError("Non-deterministic champion on seed=" + seed);
                }
                checked++;
            }
        }
        System.out.println("PASS: " + checked + " MIKAN Elimination matches finished and replayed deterministically");
    }
}
