package org.Cry_Legende.sHGuide;

import java.util.Map;
import java.util.OptionalDouble;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Condition « A opérateur B ». Les deux côtés passent par les placeholders du joueur, sauf l'expression régulière
 * de ~ (un % y serait abîmé). Deux nombres se comparent comme des nombres, sinon comme du texte sans la casse.
 */
final class Condition {

    private static final String[] OPS = {" == ", " != ", " >= ", " <= ", " > ", " < ", " ~ "};
    /** Une expression qui ne se compile pas ne trouve jamais rien. */
    private static final Pattern NEVER = Pattern.compile("(?!)");
    private static final int MAX_PATTERNS = 256;
    private static final Pattern VARIABLE = Pattern.compile("%[^%\\s]+%");
    /** Expressions des conditions « ~ », compilées une fois : celles de la config reviennent à chaque vérification de chaque joueur. */
    private static final Map<String, Pattern> PATTERNS = new ConcurrentHashMap<>();

    private Condition() {
    }

    static boolean valid(String expr) {
        if (expr == null) {
            return false;
        }
        for (String op : OPS) {
            if (expr.contains(op)) {
                return true;
            }
        }
        return false;
    }

    /** Vrai si une variable de la condition reste écrite telle quelle : son plugin n'a rien à dire de ce joueur, ou n'est pas là. */
    static boolean unreadable(String expr, Resolver r) {
        return VARIABLE.matcher(expr).results().map(MatchResult::group).anyMatch(variable -> r.resolve(variable).equals(variable));
    }

    private static Pattern pattern(String regex) {
        Pattern p = PATTERNS.get(regex);
        if (p == null) {
            try {
                p = Pattern.compile(regex);
            } catch (PatternSyntaxException e) {
                p = NEVER;
            }
            if (PATTERNS.size() >= MAX_PATTERNS) {
                PATTERNS.clear();
            }
            PATTERNS.put(regex, p);
        }
        return p;
    }

    static boolean test(String expr, Resolver r) {
        if (expr == null) {
            return false;
        }
        for (String op : OPS) {
            int at = expr.indexOf(op);
            if (at < 0) {
                continue;
            }
            String left = r.resolve(expr.substring(0, at)).trim();
            String right = expr.substring(at + op.length());
            if (op.equals(" ~ ")) {
                return pattern(right.trim()).matcher(left).find();
            }
            right = r.resolve(right).trim();
            OptionalDouble a = Num.parse(left);
            OptionalDouble b = Num.parse(right);
            boolean numbers = a.isPresent() && b.isPresent();
            return switch (op) {
                case " == " -> numbers ? a.getAsDouble() == b.getAsDouble() : left.equalsIgnoreCase(right);
                case " != " -> numbers ? a.getAsDouble() != b.getAsDouble() : !left.equalsIgnoreCase(right);
                case " >= " -> numbers && a.getAsDouble() >= b.getAsDouble();
                case " <= " -> numbers && a.getAsDouble() <= b.getAsDouble();
                case " > " -> numbers && a.getAsDouble() > b.getAsDouble();
                default -> numbers && a.getAsDouble() < b.getAsDouble();
            };
        }
        return false;
    }
}
