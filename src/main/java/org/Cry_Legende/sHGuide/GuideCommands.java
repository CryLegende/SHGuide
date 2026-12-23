package org.Cry_Legende.sHGuide;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.function.BiConsumer;

/** /guide pour les joueurs, /shguide pour l'administration. */
final class GuideCommands implements TabExecutor {

    private static final List<String> SUBS = List.of("reload", "info", "newcomers", "annonce", "set", "reset", "accueil");
    private static final List<String> ACCUEIL = List.of("nouveau", "fin", "arrivee");
    private static final List<String> FIELDS = List.of("serie", "jour", "derniere-venue", "dernier-complet", "premier-jour");
    private static final String ANNONCE_USAGE = "/shguide annonce <minutes|HH:MM> <texte> | <commande>";

    private final SHGuide plugin;

    GuideCommands(SHGuide plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        plugin.onMain(() -> run(sender, command, args));
        return true;
    }

    private void run(CommandSender sender, Command command, String[] args) {
        Messages m = plugin.messages();
        if (command.getName().equalsIgnoreCase("guide")) {
            if (!(sender instanceof Player p)) {
                m.send(sender, "joueurs-seulement");
            } else if (!p.hasPermission("shguide.use")) {
                m.send(p, "permission");
            } else if (args.length > 0 && args[0].equalsIgnoreCase("aller")) {
                goToObjective(p);
            } else if (args.length > 0 && args[0].equalsIgnoreCase("fleche")) {
                plugin.toggleArrow(p);
            } else if (args.length > 0 && args[0].equalsIgnoreCase("question")) {
                plugin.question().ask(p, null);
            } else if (args.length > 0 && args[0].equalsIgnoreCase("retour")) {
                back(p, args);
            } else if (args.length > 0 && plugin.menus().screen(args[0]) != null) {
                GuideMenu.open(plugin, p, args[0], 0);
            } else {
                GuideMenu.open(plugin, p);
            }
            return;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("nouveaux")) {
            sub = "newcomers";
        }
        if (!SUBS.contains(sub) || !sender.hasPermission("shguide.admin." + sub)) {
            m.send(sender, "utilisation", "commandes", usage(sender));
            return;
        }
        switch (sub) {
            case "reload" -> plugin.reload(sender);
            case "newcomers" -> plugin.newcomers().show(sender, days(args));
            case "annonce" -> annonce(sender, args);
            case "info" -> withSession(sender, args, (p, s) -> info(sender, p, s));
            case "set" -> set(sender, args);
            case "accueil" -> withSession(sender, args, (p, s) -> accueil(sender, p, s, args));
            default -> withSession(sender, args, (p, s) -> {
                String seen = s.state.lastSeen;
                s.state = PlayerState.fresh(p.getName());
                s.state.lastSeen = seen;
                plugin.fleche().setTarget(p, null, "");
                plugin.sessions().markDirty(p);
                plugin.sessions().refresh(p);
                m.send(sender, "reset-ok", "joueur", p.getName());
            });
        }
    }

    /**
     * /guide retour [commande] : bouton Retour d'un menu que Jake peut ouvrir. Le joueur qui y est entré par Jake retrouve
     * l'écran d'où il est parti ; les autres lancent la commande (le retour habituel du menu), ou ouvrent Jake s'il n'y en a pas.
     */
    private void back(Player p, String[] args) {
        Origine.Depart from = plugin.origine().back(p);
        if (from != null) {
            GuideMenu.open(plugin, p, from.screen(), from.page());
        } else if (args.length > 1) {
            plugin.playerCommand(p, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
        } else {
            GuideMenu.open(plugin, p);
        }
    }

    /**
     * /shguide accueil <joueur> <nouveau|fin|arrivee> : refait de lui un nouveau joueur (cadeaux, tutoriel, arrivée),
     * finit son tutoriel, ou rejoue l'arrivée là où il est. Sert aux essais.
     */
    private void accueil(CommandSender sender, Player p, Sessions.Session s, String[] args) {
        String what = args.length < 3 ? "" : args[2].toLowerCase(Locale.ROOT);
        switch (what) {
            case "nouveau" -> {
                s.state.firstDay = plugin.today().toString();
                s.state.staySeconds = 0;
                s.state.welcome.clear();
                s.state.tutoDone.clear();
                s.state.tutoStarted = null;
                s.state.tutoBase = null;
                s.state.tutoFinished = false;
                s.state.arrived = false;
                s.state.pending.removeIf(id -> id.startsWith("accueil:"));
            }
            case "fin" -> {
                s.state.tutoFinished = true;
                // la flèche de l'étape en cours s'en va, celle de l'objectif du moment peut venir
                plugin.fleche().setTarget(p, null, "");
            }
            case "arrivee" -> {
                AccueilConfig.Arrival a = plugin.settings().accueil().arrival();
                if (a != null) {
                    plugin.arrivee().play(p, a);
                }
            }
            default -> {
                plugin.messages().send(sender, "utilisation", "commandes", "/shguide accueil <joueur> <nouveau|fin|arrivee>");
                return;
            }
        }
        plugin.sessions().markDirty(p);
        plugin.sessions().refresh(p);
        plugin.messages().send(sender, "accueil-ok", "joueur", p.getName(), "action", what);
    }

    /** /shguide newcomers [jours] ; une valeur illisible vaut la semaine. */
    private static int days(String[] args) {
        try {
            return args.length < 2 ? NewcomersView.DAYS : Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            return NewcomersView.DAYS;
        }
    }

    /** /guide aller : lance le clic de l'objectif du moment (bouton « Y aller » du dialogue de retour). */
    private void goToObjective(Player p) {
        plugin.sessions().refresh(p);
        Sessions.Session s = plugin.sessions().get(p.getUniqueId());
        if (s == null) {
            plugin.messages().send(p, "chargement");
            return;
        }
        String click = s.objective == null ? "" : s.objective.click();
        if (click.isEmpty()) {
            GuideMenu.open(plugin, p);
        } else {
            plugin.runCommands(p, java.util.List.of(click));
        }
    }

    private void info(CommandSender sender, Player p, Sessions.Session s) {
        LocalDate today = plugin.today();
        long done = s.last == null ? 0 : s.last.tasks().stream().filter(Programme.TaskView::done).count();
        int total = s.last == null ? 0 : s.last.tasks().size();
        for (String line : plugin.messages().lines("chat.info", "joueur", p.getName(), "jour", String.valueOf(s.state.day),
                "palier", Integer.toString(s.state.palier), "faites", Long.toString(done), "total", Integer.toString(total),
                "serie", Integer.toString(Streak.display(s.state, today)), "record", Integer.toString(s.state.best),
                "joker", plugin.messages().text(Streak.jokerAvailable(s.state, today) ? "mots.oui" : "mots.non"),
                "venue", String.valueOf(s.state.lastSeen),
                "attente", s.state.pending.isEmpty() ? plugin.messages().text("mots.rien") : String.join(", ", s.state.pending))) {
            sender.sendMessage(Messages.chat(line));
        }
    }

    private void annonce(CommandSender sender, String[] args) {
        String rest = String.join(" ", Arrays.copyOfRange(args, Math.min(2, args.length), args.length));
        int bar = rest.lastIndexOf(" | ");
        ZonedDateTime now = ZonedDateTime.now(plugin.settings().zone());
        OptionalLong start = args.length < 3 || bar < 0 ? OptionalLong.empty()
                : Annonces.startOf(args[1], now, plugin.settings().annonceGraceMinutes());
        if (start.isEmpty()) {
            plugin.messages().send(sender, "utilisation", "commandes", ANNONCE_USAGE);
            return;
        }
        plugin.annonces().set(start.getAsLong(), rest.substring(0, bar).trim(), rest.substring(bar + 3).trim());
        plugin.sessions().refreshAllSoon();
        long minutes = Math.max(0, (start.getAsLong() - now.toInstant().toEpochMilli() + 59_999) / 60_000);
        plugin.messages().send(sender, "annonce-ok", "minutes", Long.toString(minutes));
    }

    private void set(CommandSender sender, String[] args) {
        if (args.length < 4 || !FIELDS.contains(args[2].toLowerCase(Locale.ROOT))) {
            plugin.messages().send(sender, "utilisation", "commandes",
                    "/shguide set <joueur> <" + String.join("|", FIELDS) + "> <valeur>");
            return;
        }
        String field = args[2].toLowerCase(Locale.ROOT);
        String value = args[3];
        withSession(sender, args, (p, s) -> {
            try {
                switch (field) {
                    case "serie" -> {
                        int n = Integer.parseInt(value);
                        if (n < 0) {
                            throw new NumberFormatException();
                        }
                        s.state.streak = n;
                        s.state.best = Math.max(s.state.best, n);
                    }
                    case "jour" -> s.state.day = LocalDate.parse(value).toString();
                    case "derniere-venue" -> s.state.lastSeen = LocalDate.parse(value).toString();
                    case "premier-jour" -> s.state.firstDay = value.equalsIgnoreCase("aucun") ? null : LocalDate.parse(value).toString();
                    default -> s.state.lastComplete = value.equalsIgnoreCase("aucun") ? null : LocalDate.parse(value).toString();
                }
            } catch (NumberFormatException | DateTimeParseException e) {
                plugin.messages().send(sender, "set-erreur", "champ", field, "valeur", value);
                return;
            }
            plugin.sessions().markDirty(p);
            plugin.messages().send(sender, "set-ok", "champ", field, "joueur", p.getName(), "valeur", value);
        });
    }

    private void withSession(CommandSender sender, String[] args, BiConsumer<Player, Sessions.Session> action) {
        Player p = args.length < 2 ? null : Bukkit.getPlayerExact(args[1]);
        Sessions.Session s = p == null ? null : plugin.sessions().get(p.getUniqueId());
        if (s == null) {
            plugin.messages().send(sender, "joueur-inconnu", "joueur", args.length < 2 ? "?" : args[1]);
            return;
        }
        action.accept(p, s);
    }

    private String usage(CommandSender sender) {
        List<String> allowed = SUBS.stream().filter(s -> sender.hasPermission("shguide.admin." + s)).toList();
        return allowed.isEmpty() ? "/guide" : "/shguide <" + String.join("|", allowed) + ">";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> out = new ArrayList<>();
        if (command.getName().equalsIgnoreCase("guide")) {
            if (args.length == 1) {
                List<String> subs = new ArrayList<>(plugin.menus().screens().keySet());
                subs.addAll(List.of("aller", "fleche"));
                if (sender instanceof Player p && plugin.question().possible(p)) {
                    subs.add("question");
                }
                for (String s : subs) {
                    if (s.startsWith(MenusConfig.key(args[0]))) {
                        out.add(s);
                    }
                }
            }
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            for (String s : SUBS) {
                if (sender.hasPermission("shguide.admin." + s) && s.startsWith(sub)) {
                    out.add(s);
                }
            }
        } else if (args.length == 2 && List.of("info", "set", "reset", "accueil").contains(sub) && sender.hasPermission("shguide.admin." + sub)) {
            String start = args[1].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(start)) {
                    out.add(p.getName());
                }
            }
        } else if (args.length == 3 && sub.equals("accueil") && sender.hasPermission("shguide.admin.accueil")) {
            for (String f : ACCUEIL) {
                if (f.startsWith(args[2].toLowerCase(Locale.ROOT))) {
                    out.add(f);
                }
            }
        } else if (args.length == 3 && sub.equals("set") && sender.hasPermission("shguide.admin.set")) {
            for (String f : FIELDS) {
                if (f.startsWith(args[2].toLowerCase(Locale.ROOT))) {
                    out.add(f);
                }
            }
        }
        return out;
    }
}
