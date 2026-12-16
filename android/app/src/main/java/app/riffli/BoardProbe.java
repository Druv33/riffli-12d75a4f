package app.riffli;

/**
 * Small local checkerboard detector. Only accepts an upright, fully visible eight-by-eight grid.
 */
public final class BoardProbe {
    public interface Pixels {
        int color(int x, int y);
    }

    public final int x, y;
    final float cell;
    final Pixels pixels;

    private BoardProbe(Pixels p, int x, int y, float size) {
        this.pixels = p;
        this.x = x;
        this.y = y;
        cell = size;
    }

    public int file(String s) {
        return x + Math.round((s.charAt(0) - 'a' + .5f) * cell);
    }

    public int rank(String s) {
        return y + Math.round(('8' - s.charAt(1) + .5f) * cell);
    }

    private static int light(int rgb) {
        return (((rgb >> 16) & 255) * 3 + ((rgb >> 8) & 255) * 6 + (rgb & 255)) / 10;
    }

    public static BoardProbe locate(int width, int height, Pixels p) {
        if (width < 220 || height < width * .75) return null;
        int stride = Math.max(1, width / 350), best = 0;
        BoardProbe board = null;
        for (int left = 0; left <= width * .15; left += stride) {
            float step = (width - left * 2) / 8f;
            for (int top = 0; top + step * 8 <= height; top += stride) {
                int a = light(p.color((int) (left + 2.12 * step), (int) (top + 2.18 * step)));
                int b = light(p.color((int) (left + 3.12 * step), (int) (top + 2.18 * step)));
                if (a - b < 24) continue;
                int score = 0;
                for (int r = 0; r < 8; r++)
                    for (int c = 0; c < 8; c++) {
                        int target = ((r + c) & 1) == 0 ? a : b;
                        for (int k = 0; k < 4; k++) {
                            int px = (int) (left + (c + ((k & 1) == 0 ? .085 : .915)) * step);
                            int py = (int) (top + (r + (k < 2 ? .09 : .91)) * step);
                            if (Math.abs(light(p.color(px, py)) - target) < 19) score++;
                        }
                    }
                if (score > best) {
                    best = score;
                    board = new BoardProbe(p, left, top, step);
                }
            }
        }
        return best >= 203 ? board : null;
    }

    int contrast(String square, boolean white) {
        int cx = file(square), cy = rank(square), n = 0;
        int base = light(pixels.color(cx - Math.round(.39f * cell), cy - Math.round(.37f * cell)));
        for (int x = -6; x <= 6; x++)
            for (int y = -6; y <= 6; y++) {
                int v =
                        light(
                                pixels.color(
                                        cx + Math.round(x * cell / 17),
                                        cy + Math.round(y * cell / 17)));
                if (white ? v > 245 && v > base + 9 : Math.abs(v - base) > 35) n++;
            }
        return n;
    }

    boolean empty(String square) {
        return contrast(square, false) < 6;
    }

    boolean hasWhite(String square) {
        return contrast(square, true) >= 16 && contrast(square, false) >= 11;
    }

    boolean atStart() {
        int pieces = 0;
        for (char file = 'a'; file <= 'h'; file++) {
            if (hasWhite(file + "2") && !empty(file + "7")) pieces++;
            for (int r = 3; r <= 6; r++) if (!empty(file + "" + r)) return false;
        }
        return pieces >= 6 && hasWhite("e2");
    }

    boolean moved(BoardProbe after, String from, String to) {
        return after != null
                && Math.abs(after.cell - cell) < cell * .04
                && hasWhite(from)
                && empty(to)
                && after.empty(from)
                && after.hasWhite(to);
    }
}
