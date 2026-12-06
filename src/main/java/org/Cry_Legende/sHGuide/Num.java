package org.Cry_Legende.sHGuide;

import java.util.OptionalDouble;

/** Nombres lus dans les placeholders (« 12 273 », « 5.0 », « 2,5 ») et nombres affichés aux joueurs (« 1 000 »). */
final class Num {

    private Num() {
    }

    static OptionalDouble parse(String text) {
        if (text == null) {
            return OptionalDouble.empty();
        }
        String t = text.replace(" ", "").replace(" ", "").replace(" ", "").replace(',', '.').trim();
        if (t.isEmpty() || !mayBeNumber(t)) {
            return OptionalDouble.empty();
        }
        try {
            double d = Double.parseDouble(t);
            return Double.isFinite(d) ? OptionalDouble.of(d) : OptionalDouble.empty();
        } catch (NumberFormatException e) {
            return OptionalDouble.empty();
        }
    }

    /**
     * Faux pour ce que Double.parseDouble refuserait de toute façon (« oui », « p01_03 », « 12/600 ») : les placeholders
     * de texte passent ici à chaque vérification, et l'exception coûte bien plus que ce contrôle.
     */
    private static boolean mayBeNumber(String t) {
        char first = t.charAt(0);
        boolean sign = first == '-' || first == '+';
        char lead = sign ? (t.length() > 1 ? t.charAt(1) : ' ') : first;
        if (!(lead >= '0' && lead <= '9') && lead != '.') {
            return false;
        }
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            boolean ok = c >= '0' && c <= '9' || c == '.' || c == '-' || c == '+' || c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F'
                    || c == 'x' || c == 'X' || c == 'p' || c == 'P';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    static String format(double value) {
        long n = (long) Math.floor(value);
        String digits = Long.toString(Math.abs(n));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) {
                out.append(' ');
            }
            out.append(digits.charAt(i));
        }
        return (n < 0 ? "-" : "") + out;
    }
}
