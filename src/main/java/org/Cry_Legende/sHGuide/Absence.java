package org.Cry_Legende.sHGuide;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * « Pendant votre absence » : un seul bloc de chat à la connexion, fait des lignes de la section « absence » de config.yml.
 * Chaque ligne vient d'un autre plugin par son placeholder ; le guide n'en connaît aucun. Fil principal.
 */
final class Absence {

    /**
     * Ticks entre deux lectures des lignes. Une valeur arrivée laisse encore ce temps aux autres : les plugins ne finissent
     * pas tous de lire leur base au même tick.
     */
    private static final int STEP = 10;
    private static final Pattern PLACEHOLDER = Pattern.compile("%[^%\\s]+%");

    record Config(boolean enabled, int delayTicks, int limitTicks, String title, List<String> lines) {

        static Config read(ConfigurationSection c) {
            if (c == null) {
                return new Config(false, 0, 0, "", List.of());
            }
            int delay = Math.max(1, c.getInt("delai-ticks", 40));
            return new Config(c.getBoolean("actif", true), delay, Math.max(delay, c.getInt("limite-ticks", 160)),
                    c.getString("titre", ""), List.copyOf(c.getStringList("lignes")));
        }
    }

    /** Une ligne à montrer : telle qu'elle est écrite dans la config, remplie, et ses [/commandes] cliquables. */
    record Line(String template, String text, List<String> commands) {
    }

    private final SHGuide plugin;
    /** Placeholders qui ont levé une erreur, écrits une seule fois dans la console. */
    private final Set<String> broken = ConcurrentHashMap.newKeySet();

    Absence(SHGuide plugin) {
        this.plugin = plugin;
    }

    /**
     * Les lignes qui ont quelque chose à dire : une ligne dont tous les placeholders sont vides, ou d'un plugin absent, ne
     * se montre pas. Une ligne sans placeholder accompagne les autres : seule, elle ne se montre pas.
     */
    static List<Line> visible(List<String> templates, Resolver r) {
        List<Line> out = new ArrayList<>();
        boolean any = false;
        for (String template : templates) {
            Map<String, String> values = new LinkedHashMap<>();
            boolean filled = false;
            for (Matcher m = PLACEHOLDER.matcher(template); m.find(); ) {
                String value = r.resolve(m.group());
                // un placeholder que personne ne connaît revient tel quel
                values.put(m.group(), value == null || value.equals(m.group()) ? "" : value);
                filled |= !Texte.strip(values.get(m.group())).isBlank();
            }
            if (!filled && !values.isEmpty()) {
                continue;
            }
            any |= filled;
            List<String> commands = new ArrayList<>();
            for (Matcher m = Messages.COMMAND.matcher(template); m.find(); ) {
                commands.add(fill(m.group(1), values));
            }
            out.add(new Line(template, fill(template, values), commands));
        }
        return any ? out : List.of();
    }

    /** Une seule passe : une valeur qui contient elle-même un % n'est jamais lue comme un placeholder. */
    private static String fill(String text, Map<String, String> values) {
        return PLACEHOLDER.matcher(text).replaceAll(m -> Matcher.quoteReplacement(values.getOrDefault(m.group(), m.group())));
    }

    /** Les lignes du joueur en ce moment ; vide si le bloc est éteint. */
    List<Line> lines(Player p) {
        Config c = plugin.settings().absence();
        return c.enabled() ? visible(c.lines(), text -> read(p, text)) : List.of();
    }

    private String read(Player p, String placeholder) {
        try {
            return Placeholders.resolve(p, placeholder);
        } catch (RuntimeException | LinkageError e) {
            if (broken.add(placeholder)) {
                plugin.getLogger().log(Level.WARNING, "absence.lignes : " + placeholder + " en erreur, sa ligne n'est pas montrée", e);
            }
            return "";
        }
    }

    enum Next { WAIT, SHOW, STOP }

    /**
     * Que faire à cette lecture.
     *
     * @param lines   il y a des lignes à montrer
     * @param settled il y en avait déjà à la lecture d'avant : les autres ont eu le temps d'arriver
     * @param last    l'attente est finie
     */
    static Next next(boolean lines, boolean settled, boolean last) {
        if (lines) {
            return settled || last ? Next.SHOW : Next.WAIT;
        }
        return last ? Next.STOP : Next.WAIT;
    }

    /** Connexion : le bloc est envoyé dès que ses lignes sont là, ou jamais si aucune n'arrive avant la limite. */
    void onJoin(Player p) {
        Config c = plugin.settings().absence();
        if (!c.enabled() || c.lines().isEmpty()) {
            return;
        }
        new BukkitRunnable() {
            private int ticks = c.delayTicks();
            private boolean settled;

            @Override
            public void run() {
                Sessions.Session s = plugin.sessions().get(p.getUniqueId());
                if (!p.isOnline() || s != null && s.absenceTold) {
                    cancel();
                    return;
                }
                boolean last = ticks >= c.limitTicks();
                ticks += STEP;
                // guide pas encore chargé, ou retour guidé pas encore montré : c'est lui qui dit l'absence, s'il en a les lignes
                if (s == null ? !last : s.returning) {
                    return;
                }
                List<Line> lines = lines(p);
                switch (next(!lines.isEmpty(), settled, last)) {
                    case WAIT -> settled = !lines.isEmpty();
                    case SHOW -> {
                        cancel();
                        show(p, c, lines);
                    }
                    case STOP -> cancel();
                }
            }
        }.runTaskTimer(plugin, c.delayTicks(), STEP);
    }

    private void show(Player p, Config c, List<Line> lines) {
        List<Component> block = new ArrayList<>();
        if (!c.title().isEmpty()) {
            block.add(Messages.chat(Messages.replace(c.title(), "joueur", p.getName())));
        }
        for (Line line : lines) {
            block.add(plugin.messages().clickable(line.text(), line.commands()));
        }
        p.sendMessage(Component.join(JoinConfiguration.newlines(), block));
    }
}
