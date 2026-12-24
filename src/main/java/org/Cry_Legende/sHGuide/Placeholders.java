package org.Cry_Legende.sHGuide;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Lecture des placeholders d'un joueur : PlaceholderAPI, sauf deux raccourcis.
 * <ul>
 *   <li>Un texte sans % n'a rien à remplacer : PlaceholderAPI n'est pas appelé.</li>
 *   <li>Les totaux de l'expansion « statistic » (mine_block, use_item, break_item, craft_item) sont additionnés ici : l'expansion
 *   passe en revue tous les types du jeu et cherche chacun dans une liste de types refusés qui grandit, ce qui coûte 0,4 ms par
 *   lecture et croît avec le carré du nombre de types. Le total est le même (mêmes types, même somme), en moitié moins de temps
 *   et sans que l'expansion soit installée. Il est gardé quelques secondes par joueur ({@link #keepTotals}).</li>
 * </ul>
 * Utilisable de n'importe quel fil (flèche, placeholders lus par d'autres plugins).
 */
final class Placeholders {

    private static final Map<String, Statistic> TOTALS = Map.of(
            "%statistic_mine_block%", Statistic.MINE_BLOCK,
            "%statistic_use_item%", Statistic.USE_ITEM,
            "%statistic_break_item%", Statistic.BREAK_ITEM,
            "%statistic_craft_item%", Statistic.CRAFT_ITEM);

    /** Les types que chaque statistique sait compter, trouvés à la première lecture et gardés jusqu'à l'arrêt. */
    private static final Map<Statistic, Material[]> COUNTED = new ConcurrentHashMap<>();

    /** Un total et le moment où il a été additionné (System.nanoTime). */
    private record Total(long value, long readAt) {
    }

    /** Derniers totaux de chaque joueur connecté. */
    private static final Map<UUID, Map<Statistic, Total>> KEPT = new ConcurrentHashMap<>();
    private static volatile long keepNanos;

    /** Textes dont une variable est en panne, et l'heure où la console l'a dit : une fois toutes les dix minutes chacun. */
    private static final Map<String, Long> SAID = new ConcurrentHashMap<>();
    private static final int MAX_SAID = 200;
    private static final long SAY_AGAIN_MILLIS = 600_000;
    private static final Logger LOG = Logger.getLogger("SHGuide");

    private Placeholders() {
    }

    /** Un total déjà additionné sert encore pendant ce nombre de secondes ; 0 : il est refait à chaque lecture. */
    static void keepTotals(int seconds) {
        keepNanos = TimeUnit.SECONDS.toNanos(seconds);
    }

    /** Départ d'un joueur : ses totaux sont oubliés. */
    static void forget(UUID id) {
        KEPT.remove(id);
    }

    /** Le lecteur d'un joueur. */
    static Resolver of(Player p) {
        return text -> resolve(p, text);
    }

    static String resolve(Player p, String text) {
        if (text.indexOf('%') < 0) {
            return text;
        }
        Statistic total = total(text);
        if (total != null) {
            try {
                return Long.toString(kept(p, total));
            } catch (RuntimeException e) {
                // la statistique reste lisible par PlaceholderAPI
            }
        }
        return guarded(text, t -> PlaceholderAPI.setPlaceholders(p, t));
    }

    /**
     * Une variable qui plante dans le plugin d'à côté ne plante pas le guide : le texte reste écrit tel quel, comme si ce plugin
     * n'était pas là. Sans cela, un seul joueur dont une variable est en panne arrêterait le tutoriel des suivants.
     */
    static String guarded(String text, UnaryOperator<String> reader) {
        try {
            return reader.apply(text);
        } catch (RuntimeException | LinkageError e) {
            long now = System.currentTimeMillis();
            Long said = SAID.get(text);
            if (said == null || now - said > SAY_AGAIN_MILLIS) {
                if (SAID.size() >= MAX_SAID) {
                    SAID.clear();
                }
                SAID.put(text, now);
                LOG.log(Level.WARNING, "Variable en panne, le texte reste tel quel : " + text, e);
            }
            return text;
        }
    }

    /** La statistique dont ce texte, tout entier, demande le total ; null pour tout autre texte. */
    static Statistic total(String text) {
        return text.length() < 30 && text.regionMatches(true, 0, "%statistic_", 0, 11) ? TOTALS.get(text.toLowerCase(Locale.ROOT)) : null;
    }

    private static long kept(Player p, Statistic stat) {
        long keep = keepNanos;
        if (keep <= 0) {
            return sum(p, stat);
        }
        Map<Statistic, Total> totals = KEPT.get(p.getUniqueId());
        Total known = totals == null ? null : totals.get(stat);
        long now = System.nanoTime();
        if (known != null && now - known.readAt() < keep) {
            return known.value();
        }
        long value = sum(p, stat);
        // un joueur déjà parti n'est plus gardé : personne ne l'oublierait
        if (p.isOnline()) {
            KEPT.computeIfAbsent(p.getUniqueId(), k -> new ConcurrentHashMap<>()).put(stat, new Total(value, now));
        }
        return value;
    }

    private static long sum(Player p, Statistic stat) {
        Material[] counted = COUNTED.get(stat);
        if (counted == null) {
            counted = find(p, stat);
            COUNTED.put(stat, counted);
        }
        long total = 0;
        for (Material m : counted) {
            total += p.getStatistic(stat, m);
        }
        return total;
    }

    /**
     * Les types d'objets ou de blocs (selon la statistique) pour lesquels le jeu a une statistique : ceux que l'expansion
     * additionne, c'est-à-dire tous sauf les anciens noms.
     */
    private static Material[] find(Player p, Statistic stat) {
        boolean blocks = stat.getType() == Statistic.Type.BLOCK;
        List<Material> out = new ArrayList<>();
        for (Material m : Material.values()) {
            String name = m.name();
            if (name.startsWith("LEGACY_") || (blocks ? !m.isBlock() : !m.isItem())
                    || stat == Statistic.MINE_BLOCK && (name.equals("GRASS") || name.equals("SOIL"))) {
                continue;
            }
            try {
                p.getStatistic(stat, m);
                out.add(m);
            } catch (IllegalArgumentException e) {
                // ce type n'a pas cette statistique
            }
        }
        return out.toArray(new Material[0]);
    }
}
