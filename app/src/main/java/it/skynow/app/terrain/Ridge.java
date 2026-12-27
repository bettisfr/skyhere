package it.skynow.app.terrain;

import java.util.ArrayList;
import java.util.List;

/**
 * A crest in sight, with farther land or the sky behind it: one angle for each ray from {@code first} on, which may
 * go past north. {@code distance} is its mean, and {@code depth}, from 0 to 1, tells how much is hidden behind it.
 */
record Ridge(int first, float[] angles, float distance, float depth) {
    /** Shorter ones, in rays, are bumps of the ground or of the data. */
    private static final int SHORTEST = 8;
    private static final double STEEPEST = .35;

    /** The point where one ray leaves a crest; {@code gap} is how far behind it land is seen again, in metres. */
    record Crest(float angle, float distance, float gap) {}

    private static final class Chain {
        final int first;
        final List<Crest> crests = new ArrayList<>();

        Chain(int first, Crest crest) {
            this.first = first;
            crests.add(crest);
        }

        Crest last() {
            return crests.get(crests.size() - 1);
        }

        Ridge ridge() {
            float[] angles = new float[crests.size()];
            double distance = 0, depth = 0;
            for (int i = 0; i < angles.length; i++) {
                Crest crest = crests.get(i);
                angles[i] = crest.angle;
                distance += crest.distance;
                depth += Math.min(1, crest.gap / (crest.distance * .5));
            }
            return new Ridge(first, angles, (float) (distance / angles.length), (float) (depth / angles.length));
        }
    }

    /** Joins the crests of neighbouring rays, all around; the farthest ridges first. */
    static List<Ridge> join(List<List<Crest>> rays) {
        List<Chain> all = new ArrayList<>(), open = new ArrayList<>();
        for (int ray = 0; ray < rays.size(); ray++) {
            List<Chain> next = new ArrayList<>();
            for (Crest crest : rays.get(ray)) {
                Chain chain = nearest(open, crest);
                if (chain == null) {
                    chain = new Chain(ray, crest);
                    all.add(chain);
                } else {
                    open.remove(chain);
                    chain.crests.add(crest);
                }
                next.add(chain);
            }
            open = next;
        }
        // Those that reach the last ray go on in those that start at north.
        for (Chain start : List.copyOf(all)) {
            if (start.first != 0) continue;
            Chain chain = nearest(open, start.crests.get(0));
            if (chain == null) continue;
            open.remove(chain);
            if (chain == start) {
                chain.crests.add(start.crests.get(0));
            } else {
                chain.crests.addAll(start.crests);
                all.remove(start);
            }
        }
        List<Ridge> ridges = new ArrayList<>();
        for (Chain chain : all) if (chain.crests.size() >= SHORTEST) ridges.add(chain.ridge());
        ridges.sort((a, b) -> Float.compare(b.distance, a.distance));
        return List.copyOf(ridges);
    }

    private static Chain nearest(List<Chain> chains, Crest crest) {
        Chain best = null;
        double closest = Math.max(150, crest.distance * .06);
        for (Chain chain : chains) {
            double apart = Math.abs(chain.last().distance - crest.distance);
            if (apart > closest || Math.abs(chain.last().angle - crest.angle) > STEEPEST) continue;
            closest = apart;
            best = chain;
        }
        return best;
    }
}
