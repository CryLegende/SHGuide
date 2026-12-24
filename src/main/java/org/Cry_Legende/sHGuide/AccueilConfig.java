package org.Cry_Legende.sHGuide;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Section « accueil » de config.yml : cadeaux d'accueil (rester, demain), tutoriel en étapes, arrivée sur l'île et
 * flèche vers l'étape. Seuls les nouveaux joueurs (premier jour connu du guide) en profitent.
 */
record AccueilConfig(boolean enabled, Stay stay, Tomorrow tomorrow, Tutorial tutorial, Arrival arrival, Arrow arrow) {

    /**
     * Cadeau donné après « minutes » de jeu, compté seulement quand « compte-si » est vrai (pas AFK), ou dès que l'étape
     * « fromStep » du tutoriel commence si elle vient avant. « barInTutorial » : sa barre s'affiche aussi pendant le tutoriel.
     */
    record Stay(int minutes, String countIf, String text, List<String> commands, BossBar.Color color, String fromStep,
                boolean barInTutorial) {
    }

    /** Cadeau du lendemain : à prendre du jour suivant le premier jour jusqu'à « jours » jours après. */
    record Tomorrow(int days, String text, List<String> commands, String dialogIf, List<String> dialog, long delayTicks,
                    int barSeconds, BossBar.Color color) {
    }

    /**
     * « barTicks » : ticks entre deux mises à jour de la barre ; « fullTicks » : temps où une étape faite la garde pleine ;
     * « time » : heure du jeu montrée au joueur tant qu'il apprend, -1 pour celle du serveur ; « whileIf » : le tutoriel
     * s'arrête, sans rien donner, pour un joueur chez qui l'une de ces conditions est fausse ; « firstMove » : ce qui dit que le
     * joueur a fait le geste à apprendre, pour les chiffres du staff ; « titleDelay » : ticks entre l'annonce d'un titre
     * (%shguide_titre%, un panneau s'efface) et ce titre ; « calm » : secondes, au moins, avant « endAfter », où rien d'autre que la
     * fin (« end », son titre, sa fenêtre) ne vient au joueur.
     */
    record Tutorial(List<Step> steps, BossBar.Color color, List<String> end, String endText, int checkSeconds, int barTicks,
                    int fullTicks, List<java.util.regex.Pattern> hidden, long time, List<String> whileIf,
                    List<String> firstMove, int titleDelay, int calm, String endTitle, String endSubtitle, List<String> endAfter) {
    }

    /**
     * Étape du tutoriel : faite quand toutes les conditions de « fait-si » sont vraies. « cible » (monde x y z, avec
     * placeholders) donne la flèche ; « debut » est lancé quand l'étape devient la suivante, « recompense » quand elle
     * est faite. « progres » (sur « sur ») ou « progres-si » remplit la barre, voir {@link EtapeProgres}. « passe-si » : étape
     * passée sans un mot (elle ne vaut pas pour ce joueur), sa récompense est donnée quand même et « si-passee » est lancé. « titre » et « sous-titre » :
     * montrés en grand quand elle commence ; « sous-titre-ailleurs » le remplace tant que « ici-si » est faux (le joueur n'est pas
     * là où elle se fait). « compteur » : la barre écrit aussi l'avancée, 8/16. « pause-apres » : secondes avant le titre de
     * l'étape suivante, le temps que celle-ci finisse de se jouer à l'écran. « relances » : ce qui aide un joueur qui n'avance plus, voir {@link Relance}.
     */
    record Step(String id, String text, List<String> lore, List<String> doneIf, String click, String icon,
                String target, String targetName, List<String> start, List<String> reward, String rewardText,
                List<String> progress, double over, List<String> progressIf, List<String> skipIf, List<String> skipCommands,
                String title, String subtitle, List<String> hereIf, String subtitleAway, boolean counted, int pause, List<Relance> nudges) {
    }

    /**
     * Aide lancée après « seconds » secondes sans avancer dans l'étape (l'AFK ne compte pas) : « titre » remontre le titre de
     * l'étape, « barre texte » écrit au-dessus de la barre d'objets, le reste est une commande.
     */
    record Relance(int seconds, String action) {
    }

    /** Arrivée d'un nouveau joueur dans le monde des îles : il descend doucement vers son île sous un grand titre. */
    record Arrival(String world, double height, int fallSeconds, double speed, float pitch, float endPitch, String title,
                   String subtitle, int fadeIn, int stay, int fadeOut, boolean alone, int quietSeconds, String sound,
                   String bar, List<Timed> commands, List<String> waitIf, String waitBar) {

        /** Durée du titre, ou de la descente si elle est plus longue : les autres titres attendent jusque-là. */
        int keepTicks() {
            int descent = speed > 0 ? (int) Math.ceil(height / speed * 20) + 20 : 0;
            return Math.max(fadeIn + stay + fadeOut, descent);
        }
    }

    record Timed(long tick, String command) {
    }

    record Arrow(boolean enabled, String item, float scale, double ahead, double height, double minDistance,
                 double arrivedDistance, int glowColor, float yawOffset, float labelScale, double labelAbove, FlecheReglages tuning) {
    }

    /** « regard-final » absent : le joueur garde le regard de la descente. */
    static final double NO_LOOK = 1000;

    static final AccueilConfig DISABLED = new AccueilConfig(false,
            new Stay(10, "", "", List.of(), BossBar.Color.YELLOW, "", true),
            new Tomorrow(3, "", List.of(), "", List.of(), 60, 15, BossBar.Color.BLUE),
            new Tutorial(List.of(), BossBar.Color.GREEN, List.of(), "", 2, 4, 25, List.of(), -1, List.of(), List.of(), 0, 0,
                    "", "", List.of()),
            null,
            new Arrow(false, "SPECTRAL_ARROW", 0.8f, 2.2, 0.7, 6, 4, -1, 0, 0.6f, 0.35, FlecheReglages.DEFAULT));

    static AccueilConfig read(ConfigurationSection c) {
        if (c == null || !c.getBoolean("actif", true)) {
            return DISABLED;
        }
        ConfigurationSection r = c.getConfigurationSection("rester");
        Stay stay = r == null ? DISABLED.stay() : new Stay(Math.max(0, r.getInt("minutes", 10)),
                r.getString("compte-si", ""), r.getString("texte", ""), List.copyOf(r.getStringList("commandes")),
                color(r.getString("couleur-barre", "YELLOW")), r.getString("des-l-etape", ""),
                r.getBoolean("barre-pendant-tutoriel", true));
        ConfigurationSection d = c.getConfigurationSection("demain");
        Tomorrow tomorrow = d == null ? DISABLED.tomorrow() : new Tomorrow(Math.max(1, d.getInt("jours", 3)),
                d.getString("texte", ""), List.copyOf(d.getStringList("commandes")), d.getString("dialogue-si", ""),
                List.copyOf(d.getStringList("dialogue")), Math.max(0, d.getLong("delai-ticks", 60)),
                Math.max(0, d.getInt("rappel-secondes", 15)), color(d.getString("couleur-barre", "BLUE")));
        ConfigurationSection t = c.getConfigurationSection("tutoriel");
        Tutorial tutorial = t == null ? DISABLED.tutorial() : new Tutorial(steps(t.getConfigurationSection("etapes")),
                color(t.getString("couleur-barre", "GREEN")), List.copyOf(t.getStringList("fin")), t.getString("fin-texte", ""),
                Math.max(1, t.getInt("verification-secondes", 2)), Math.max(1, t.getInt("barre-ticks", 4)),
                Math.max(0, t.getInt("barre-pleine-ticks", 25)), hidden(t.getStringList("messages-caches")),
                Math.max(-1, t.getLong("heure", -1)), List.copyOf(conditions(t, "", "tant-que")),
                List.copyOf(conditions(t, "", "premier-geste")), Math.max(0, t.getInt("titre-attente-ticks", 0)),
                Math.max(0, t.getInt("fin-calme", 0)), t.getString("fin-titre", ""), t.getString("fin-sous-titre", ""),
                List.copyOf(t.getStringList("fin-ensuite")));
        ConfigurationSection a = c.getConfigurationSection("arrivee");
        Arrival arrival = a == null || a.getString("monde", "").isEmpty() ? null : new Arrival(a.getString("monde"),
                a.getDouble("hauteur", 18), Math.max(0, a.getInt("chute-secondes", 7)),
                Math.max(0, a.getDouble("vitesse-descente", 3)), (float) a.getDouble("regard-bas", 55),
                (float) a.getDouble("regard-final", NO_LOOK),
                a.getString("titre", ""), a.getString("sous-titre", ""), a.getInt("titre-apparition-ticks", 15),
                a.getInt("titre-duree-ticks", 70), a.getInt("titre-disparition-ticks", 20),
                a.getBoolean("titre-seul", true), Math.max(0, a.getInt("chat-calme", 0)), a.getString("son", ""),
                a.getString("barre", ""), timed(a.getStringList("commandes")), List.copyOf(conditions(a, "", "attente-si")),
                a.getString("attente", ""));
        ConfigurationSection f = c.getConfigurationSection("fleche");
        Arrow arrow = f == null ? DISABLED.arrow() : new Arrow(f.getBoolean("actif", true),
                f.getString("objet", "SPECTRAL_ARROW"), (float) f.getDouble("taille", 0.8), f.getDouble("devant", 2.2),
                f.getDouble("hauteur", 0.7), f.getDouble("distance-min", 6), f.getDouble("arrive", 4),
                rgb(f.getString("lueur", "")), (float) f.getDouble("rotation-en-plus", 0),
                (float) f.getDouble("taille-texte", 0.6), f.getDouble("texte-au-dessus", 0.35),
                FlecheReglages.read(f.getConfigurationSection("reglages")));
        return new AccueilConfig(true, stay, tomorrow, tutorial, arrival, arrow);
    }

    private static List<Step> steps(ConfigurationSection sec) {
        List<Step> out = new ArrayList<>();
        if (sec == null) {
            return out;
        }
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null) {
                continue;
            }
            List<String> doneIf = conditions(s, id, "fait-si");
            if (doneIf.isEmpty()) {
                throw new IllegalArgumentException("accueil.tutoriel.etapes." + id + " : fait-si manquant");
            }
            double over = s.getDouble("sur", 1);
            if (over <= 0) {
                throw new IllegalArgumentException("accueil.tutoriel.etapes." + id + ".sur : nombre plus grand que 0 attendu");
            }
            List<String> progress = s.isList("progres") ? s.getStringList("progres")
                    : s.getString("progres", "").isBlank() ? List.of() : List.of(s.getString("progres"));
            out.add(new Step(id, s.getString("texte", id), List.copyOf(s.getStringList("description")),
                    List.copyOf(doneIf), s.getString("clic", ""), s.getString("icone", "PAPER"), s.getString("cible", ""),
                    s.getString("cible-nom", ""), List.copyOf(s.getStringList("debut")),
                    List.copyOf(s.getStringList("recompense")), s.getString("recompense-texte", ""),
                    List.copyOf(progress), over, List.copyOf(conditions(s, id, "progres-si")),
                    List.copyOf(conditions(s, id, "passe-si")), List.copyOf(s.getStringList("si-passee")), s.getString("titre", ""), s.getString("sous-titre", ""),
                    List.copyOf(conditions(s, id, "ici-si")), s.getString("sous-titre-ailleurs", ""),
                    s.getBoolean("compteur", false), Math.max(0, s.getInt("pause-apres", 0)),
                    nudges(id, s.getStringList("relances"))));
        }
        return List.copyOf(out);
    }

    private static List<java.util.regex.Pattern> hidden(List<String> lines) {
        List<java.util.regex.Pattern> out = new ArrayList<>();
        for (String line : lines) {
            try {
                out.add(java.util.regex.Pattern.compile(line, java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE));
            } catch (java.util.regex.PatternSyntaxException e) {
                throw new IllegalArgumentException("accueil.tutoriel.messages-caches : expression illisible, " + line);
            }
        }
        return List.copyOf(out);
    }

    /** « 15 titre » : 15 secondes sans avancer. */
    private static List<Relance> nudges(String id, List<String> lines) {
        List<Relance> out = new ArrayList<>();
        for (String line : lines) {
            String[] parts = line.trim().split("\\s+", 2);
            if (parts.length < 2 || !parts[0].matches("\\d{1,5}")) {
                throw new IllegalArgumentException("accueil.tutoriel.etapes." + id + ".relances : « secondes action » attendu, " + line);
            }
            out.add(new Relance(Integer.parseInt(parts[0]), parts[1]));
        }
        out.sort(java.util.Comparator.comparingInt(Relance::seconds));
        return List.copyOf(out);
    }

    private static List<String> conditions(ConfigurationSection s, String id, String key) {
        List<String> out = s.getStringList(key);
        for (String cond : out) {
            if (!Condition.valid(cond)) {
                throw new IllegalArgumentException("accueil.tutoriel." + (id.isEmpty() ? "" : "etapes." + id + ".") + key + " : condition sans opérateur, " + cond);
            }
        }
        return out;
    }

    /** « 40 commande » : la commande part 40 ticks après le début de l'arrivée. */
    private static List<Timed> timed(List<String> lines) {
        List<Timed> out = new ArrayList<>();
        for (String line : lines) {
            String l = line.trim();
            int sp = l.indexOf(' ');
            if (sp < 0) {
                throw new IllegalArgumentException("accueil.arrivee.commandes : « ticks commande » attendu, " + line);
            }
            try {
                out.add(new Timed(Math.max(0, Long.parseLong(l.substring(0, sp))), l.substring(sp + 1).trim()));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("accueil.arrivee.commandes : ticks illisibles, " + line);
            }
        }
        return List.copyOf(out);
    }

    private static BossBar.Color color(String name) {
        try {
            return BossBar.Color.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("couleur de barre inconnue : " + name);
        }
    }

    /** « #5CFFB0 » → 0x5CFFB0 ; vide = pas de lueur (-1). */
    private static int rgb(String hex) {
        if (hex == null || hex.isBlank()) {
            return -1;
        }
        try {
            return Integer.parseInt(hex.trim().replace("#", ""), 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("accueil.fleche.lueur : couleur illisible, " + hex);
        }
    }
}
