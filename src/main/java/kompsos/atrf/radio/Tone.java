package kompsos.atrf.radio;

/** Makes a sound of one pitch at a time, without a click when the pitch changes. */
public final class Tone {
    /** Samples in a second and in a tick. Everything that goes through a radio or an audio cable has this rate. */
    public static final int RATE = 11020, TICK = RATE / 20;
    static final double LOUD = 16000;

    private double at;

    short next(double hertz) {
        at += hertz / RATE;
        at -= Math.floor(at);
        return (short) (Math.sin(at * 2 * Math.PI) * LOUD);
    }

    /** A tick of one pitch, such as the beep of a telegraph. */
    public short[] tick(double hertz) {
        final short[] samples = new short[TICK];
        for (int i = 0; i < TICK; i++) samples[i] = next(hertz);
        return samples;
    }
}
