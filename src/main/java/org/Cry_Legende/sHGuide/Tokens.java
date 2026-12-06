package org.Cry_Legende.sHGuide;

import java.util.Map;

/** Remplace les {jetons} d'un texte ; un jeton inconnu reste tel quel. Une seule lecture du texte, quel que soit le nombre de jetons. */
final class Tokens {

    private Tokens() {
    }

    static String apply(String text, Map<String, String> tokens) {
        return apply(text, tokens, null, null);
    }

    /** Comme {@link #apply(String, Map)}, avec un jeton de plus qui passe avant ceux de « tokens » (le {i} d'une boucle). */
    static String apply(String text, Map<String, String> tokens, String extraKey, String extraValue) {
        if (text == null) {
            return "";
        }
        int open = text.indexOf('{');
        if (open < 0) {
            return text;
        }
        StringBuilder out = null;
        int copied = 0;
        while (open >= 0) {
            int close = text.indexOf('}', open + 1);
            if (close < 0) {
                break;
            }
            String key = text.substring(open + 1, close);
            boolean extra = key.equals(extraKey);
            if (extra || tokens.containsKey(key)) {
                String value = extra ? extraValue : tokens.get(key);
                if (out == null) {
                    out = new StringBuilder(text.length() + 16);
                }
                out.append(text, copied, open).append(value == null ? "" : value);
                copied = close + 1;
                open = text.indexOf('{', copied);
            } else {
                // une accolade qui n'ouvre aucun jeton : le suivant peut commencer juste après
                open = text.indexOf('{', open + 1);
            }
        }
        if (out == null) {
            return text;
        }
        return out.append(text, copied, text.length()).toString();
    }
}
