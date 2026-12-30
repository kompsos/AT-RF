package kompsos.atrf.block;

/** Where the keys of a keyboard are, so that hands can press the right ones. */
public final class Keyboard {
    public static final int LEFT = 0, RIGHT = 1;
    private static final String[] ROWS = {"zxcvbnm,./", "asdfghjkl;", "qwertyuiop", "1234567890"};
    private static final String[] SHIFTED = {"ZXCVBNM<>?", "ASDFGHJKL:", "QWERTYUIOP", "!@#$%^&*()"};

    private Keyboard() {}

    /** From 0 to 1: from the left end to the right one, and from the row that is nearest to the player to the last one. */
    public static float[] place(char key) {
        for (int row = 0; row < ROWS.length; row++) {
            final int at = Math.max(ROWS[row].indexOf(key), SHIFTED[row].indexOf(key));
            if (at >= 0) return new float[]{0.12F + at * 0.075F + (3 - row) * 0.015F, (row + 1) / 4F};
        }
        return switch (key) {
            case ' ' -> new float[]{0.55F, 0};
            case '\r' -> new float[]{0.95F, 0.5F};
            case 127 -> new float[]{0.95F, 1};
            case '\t' -> new float[]{0.03F, 0.75F};
            case 27 -> new float[]{0.95F, 0};
            default -> new float[]{key < ' ' ? 0.08F : 0.9F, key < ' ' ? 0 : 0.75F};
        };
    }

    public static int hand(char key) {
        return place(key)[0] < 0.5F ? LEFT : RIGHT;
    }
}
