package app.riffli;

import java.util.*;

/** Streaming photo descriptors. Pixel samples are discarded before reading the next file. */
final class AlbumIndex {
    static final int SIDE = 64;

    static final class Photo {
        final String id, name;
        final int width, height;
        final long size;
        final double score;
        final long edges;
        final byte[] grid;
        String sha, relation = "";
        Photo keeper;

        Photo(String id, String name, int width, int height, long size, int[] argb) {
            if (argb.length != SIDE * SIDE || width <= 0 || height <= 0)
                throw new IllegalArgumentException();
            this.id = id;
            this.name = name;
            this.width = width;
            this.height = height;
            this.size = size;
            int[] y = new int[argb.length], sums = new int[8 * 8 * 3];
            int clipped = 0;
            double brightness = 0, sharpness = 0;
            for (int i = 0; i < argb.length; i++) {
                int c = argb[i], r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                y[i] = (r * 77 + g * 150 + b * 29) >> 8;
                if (y[i] < 12 || y[i] > 244) clipped++;
                brightness += y[i];
                int offset = ((i / SIDE / 8) * 8 + (i % SIDE) / 8) * 3;
                sums[offset] += r;
                sums[offset + 1] += g;
                sums[offset + 2] += b;
            }
            grid = new byte[sums.length];
            for (int k = 0; k < sums.length; k++) grid[k] = (byte) (sums[k] / 64);
            long hash = 0;
            for (int row = 0; row < 8; row++)
                for (int x = 0; x < 8; x++) {
                    int a = (row * 8 + x) * 3, b = (row * 8 + (x + 1) % 8) * 3;
                    hash =
                            (hash << 1)
                                    | (sums[a] + sums[a + 1] + sums[a + 2]
                                                    > sums[b] + sums[b + 1] + sums[b + 2]
                                            ? 1
                                            : 0);
                }
            edges = hash;
            for (int row = 1; row < SIDE - 1; row++)
                for (int x = 1; x < SIDE - 1; x++) {
                    int i = row * SIDE + x;
                    int edge = Math.abs(4 * y[i] - y[i - 1] - y[i + 1] - y[i - SIDE] - y[i + SIDE]);
                    sharpness += Math.min(90, edge);
                }
            double exposure = 1 - Math.abs(brightness / y.length - 126) / 130;
            double resolution =
                    Math.min(1, Math.log1p((double) width * height / 300000) / Math.log(31));
            score =
                    46 * (1 - Math.exp(-sharpness / (62 * 62 * 23)))
                            + 23 * exposure
                            + 19 * resolution
                            + 12 * (1 - clipped / (double) y.length);
        }

        boolean near(Photo o) {
            if (Long.bitCount(edges ^ o.edges) > 3
                    || Math.abs(((double) width * o.height) / (height * (double) o.width) - 1)
                            > .025) return false;
            int diff = 0;
            for (int k = 0; k < grid.length; k++) {
                diff += Math.abs((grid[k] & 255) - (o.grid[k] & 255));
                if (diff > grid.length * 8) return false;
            }
            return true;
        }

        boolean exact() {
            return "Exact copy".equals(relation);
        }
    }

    /** Hash matches prove identical bytes. Visual similarity only suggests manual comparison. */
    static void rank(List<Photo> photos) {
        photos.sort(
                Comparator.comparingDouble((Photo p) -> p.score)
                        .reversed()
                        .thenComparing(p -> p.name));
        Map<String, Photo> exact = new HashMap<>();
        Map<Integer, List<Photo>> bands = new HashMap<>();
        for (Photo p : photos) {
            p.relation = "";
            p.keeper = null;
            if (p.sha != null) {
                Photo same = exact.putIfAbsent(p.sha, p);
                if (same != null) {
                    p.keeper = same;
                    p.relation = "Exact copy";
                    continue;
                }
            }
            for (int k = 0; k < 4 && p.keeper == null; k++) {
                int key = (k << 16) | (int) ((p.edges >>> (16 * k)) & 65535);
                List<Photo> candidates = bands.get(key);
                if (candidates == null) continue;
                for (Photo c : candidates)
                    if (p.near(c)) {
                        p.keeper = c;
                        p.relation = "Similar";
                        break;
                    }
            }
            if (p.keeper == null)
                for (int k = 0; k < 4; k++) {
                    int key = (k << 16) | (int) ((p.edges >>> (16 * k)) & 65535);
                    List<Photo> group = bands.computeIfAbsent(key, x -> new ArrayList<>());
                    if (group.size() < 256) group.add(p);
                }
        }
    }

    static Set<String> select(List<Photo> photos, boolean duplicates, int bestCount) {
        Set<String> result = new LinkedHashSet<>();
        for (Photo p : photos) {
            if (duplicates && p.exact()) result.add(p.id);
            if (!duplicates && p.keeper == null && result.size() < bestCount) result.add(p.id);
        }
        return result;
    }
}
