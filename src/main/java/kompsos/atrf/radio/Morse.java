package kompsos.atrf.radio;

import java.util.HashMap;
import java.util.Map;

/** Letters and digits as dots and dashes. */
public final class Morse {
    private static final String[] CODES = (".- -... -.-. -.. . ..-. --. .... .. .--- -.- .-.. -- -. --- .--. --.- .-. ... - ..- ...- .-- -..- -.-- --.. "
            + "----- .---- ..--- ...-- ....- ..... -.... --... ---.. ----. .-.-.- --..-- ..--.. -..-. -...-").split(" ");
    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,?/=";
    private static final Map<String, Character> READ = new HashMap<>();

    static {
        for (int i = 0; i < CODES.length; i++) READ.put(CODES[i], LETTERS.charAt(i));
    }

    private Morse() {}

    /** What dots and dashes mean, or * when they mean nothing. */
    public static char letter(String code) {
        return READ.getOrDefault(code, '*');
    }
}
