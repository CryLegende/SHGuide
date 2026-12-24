package org.Cry_Legende.sHGuide;

import net.kyori.adventure.bossbar.BossBar;
import org.Cry_Legende.socle.DialogBlindness;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;

/**
 * Accueil des nouveaux joueurs : cadeau pour être resté « minutes » minutes, cadeau du lendemain annoncé dès le premier
 * jour, tutoriel en étapes avec sa barre et sa flèche. Les cadeaux passent par les récompenses de Jake (/jake).
 */
final class Accueil {

    /** Barre montrée à un joueur, avec le texte (non décodé) qu'elle porte. */
    private static final class Bar {
        final BossBar bar;
        String text;

        Bar(BossBar bar, String text) {
            this.bar = bar;
            this.text = text;
        }
    }

    private final SHGuide plugin;
    private final Map<UUID, Bar> stayBars = new HashMap<>();
    private final Map<UUID, Bar> tomorrowBars = new HashMap<>();
    private final Map<UUID, Long> tomorrowUntil = new HashMap<>();
    private final Map<UUID, Bar> tutoBars = new HashMap<>();
    /** Fin (en millisecondes) du temps où la barre reste pleine, l'étape venant d'être faite. */
    private final Map<UUID, Long> tutoFullUntil = new HashMap<>();
    /** Depuis quand (en millisecondes de jeu, AFK non compté) l'étape n'avance plus, et les relances déjà faites. */
    private static final class Stall {
        String step = "";
        double raw = -1;
        long millis;
        long seen;
        int sent;
        boolean away;
    }

    private final Map<UUID, Stall> stalls = new HashMap<>();
    /** Étape dont le titre attend que la fenêtre ouverte à l'écran soit refermée. */
    private final Map<UUID, String> waitingTitles = new HashMap<>();
    /** Heure avant laquelle un titre en attente ne se montre pas (« pause-apres »). */
    private final Map<UUID, Long> notBefore = new HashMap<>();
    /** Jusqu'à quand un titre est à l'écran (%shguide_titre%). Lu par le fil de SHTab. */
    private final Map<UUID, Long> titleUntil = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long TITLE_MILLIS = 4500;
    /** Tutoriel tout juste fini : heure à partir de laquelle ce qui attendait peut venir, une fois sa dernière fenêtre refermée. */
    private final Map<UUID, Long> ending = new java.util.concurrent.ConcurrentHashMap<>();
    /** Posée par nos plugins tant qu'une de leurs fenêtres est à l'écran (DialogBlindness). */
    private static final org.bukkit.NamespacedKey WINDOW = java.util.Objects.requireNonNull(
            org.bukkit.NamespacedKey.fromString("skyhand:dialogue_aveugle"));
    private int ticks;
    private int seconds;

    Accueil(SHGuide plugin) {
        this.plugin = plugin;
    }

    /** Jours depuis le premier jour ; -1 pour un joueur venu avant l'accueil. */
    static long daysSinceFirst(PlayerState s, LocalDate today) {
        return s.firstDay == null ? -1 : ChronoUnit.DAYS.between(LocalDate.parse(s.firstDay), today);
    }

    static boolean stayActive(PlayerState s, AccueilConfig c, LocalDate today) {
        // relu chaque seconde pour tout joueur venu depuis l'accueil : presque tous ont déjà leur cadeau, la date n'est lue qu'après
        if (!c.enabled() || s.firstDay == null || s.welcome.contains("rester") || c.stay().minutes() <= 0 || c.stay().commands().isEmpty()) {
            return false;
        }
        long days = daysSinceFirst(s, today);
        return days >= 0 && days <= c.tomorrow().days();
    }

    static boolean tutorialActive(PlayerState s, AccueilConfig c) {
        return c.enabled() && s.firstDay != null && !s.tutoFinished && !s.tutoOver && !c.tutorial().steps().isEmpty();
    }

    /** Le joueur est dans le tutoriel, ou en lit la fin : ce qui n'en fait pas partie attend. Lu par les fils des variables. */
    boolean learning(UUID id, PlayerState s, AccueilConfig c) {
        return ending.containsKey(id) || tutorialActive(s, c);
    }

    /** La dernière étape vient d'être faite, le joueur lit encore ce qui va avec. */
    boolean ending(UUID id) {
        return ending.containsKey(id);
    }

    /** « tant-que » : relu à la connexion puis à chaque vérification, tant que le tutoriel n'est pas fini. */
    private void checkStillNeeded(Player p, PlayerState s, AccueilConfig c) {
        if (!s.tutoFinished && !c.tutorial().whileIf().isEmpty()) {
            s.tutoOver = over(c.tutorial().whileIf(), Placeholders.of(p), plugin.today().toString().equals(s.firstDay));
        }
    }

    /**
     * Vrai si une condition de « tant-que » est fausse. Le premier jour, une variable qu'on ne peut pas lire (son plugin charge encore
     * le joueur, ou n'est plus là) ne ferme rien : un débutant garde son tutoriel.
     */
    static boolean over(List<String> whileIf, Resolver r, boolean firstDay) {
        return whileIf.stream().anyMatch(expr -> !Condition.test(expr, r) && !(firstDay && Condition.unreadable(expr, r)));
    }

    /** Première étape pas encore faite ; null si tout est fait. */
    static AccueilConfig.Step currentStep(PlayerState s, AccueilConfig c) {
        for (AccueilConfig.Step st : c.tutorial().steps()) {
            if (!s.tutoDone.contains(st.id())) {
                return st;
            }
        }
        return null;
    }

    /** Numéro (1 à total) de l'étape en cours. */
    static int stepNumber(PlayerState s, AccueilConfig c) {
        List<AccueilConfig.Step> steps = c.tutorial().steps();
        for (int i = 0; i < steps.size(); i++) {
            if (!s.tutoDone.contains(steps.get(i).id())) {
                return i + 1;
            }
        }
        return steps.size();
    }

    static String clock(int totalSeconds) {
        int s = Math.max(0, totalSeconds);
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    /** Session prête : le cadeau du lendemain attend le joueur revenu un autre jour. */
    void onSessionReady(Player p, Sessions.Session s, boolean back) {
        AccueilConfig c = plugin.settings().accueil();
        if (!c.enabled() || s.state.firstDay == null) {
            return;
        }
        checkStillNeeded(p, s.state, c);
        LocalDate today = plugin.today();
        long days = daysSinceFirst(s.state, today);
        AccueilConfig.Tomorrow t = c.tomorrow();
        // pendant le tutoriel, une seule barre : la sienne ; « revenez demain » se dit à sa fin (afterEnd)
        if (days == 0 && s.state.welcome.contains("rester") && !t.commands().isEmpty() && t.barSeconds() > 0 && !tutorialActive(s.state, c)) {
            tomorrowUntil.put(p.getUniqueId(), System.currentTimeMillis() + t.barSeconds() * 1000L);
        }
        if (days < 1 || days > t.days() || s.state.welcome.contains("demain") || t.commands().isEmpty()) {
            return;
        }
        s.state.welcome.add("demain");
        s.state.pending.add("accueil:demain");
        s.dirty = true;
        plugin.moments().fire(p, Moments.CADEAU_PRET, Map.of("cadeaux", Integer.toString(s.state.pending.size())));
        if (back) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) {
                return;
            }
            plugin.sound(p, "cadeau");
            Resolver r = Placeholders.of(p);
            if (!t.dialogIf().isEmpty() && !t.dialog().isEmpty() && Condition.test(t.dialogIf(), r)) {
                plugin.runCommands(p, t.dialog());
                return;
            }
            Messages m = plugin.messages();
            m.send(p, "accueil-demain-pret", "gain", t.text());
            m.sendClickable(p, "retour.bouton-cadeau", "guide recompenses");
        }, t.delayTicks());
    }

    void forget(Player p) {
        UUID id = p.getUniqueId();
        stayBars.remove(id);
        tomorrowBars.remove(id);
        tomorrowUntil.remove(id);
        tutoBars.remove(id);
        tutoFullUntil.remove(id);
        stalls.remove(id);
        waitingTitles.remove(id);
        notBefore.remove(id);
        titleUntil.remove(id);
        ending.remove(id);
    }

    /** Un titre du tutoriel est à l'écran, ou va s'y mettre : ce qui le gênerait (le panneau de droite) s'efface. */
    boolean titleShown(UUID id) {
        Long until = titleUntil.get(id);
        return ending.containsKey(id) || until != null && System.currentTimeMillis() < until;
    }

    /** Le joueur vient de se poser sur son île : le titre de son étape, retenu pendant la descente, se montre. */
    void landed(Player p) {
        Sessions.Session s = plugin.sessions().get(p.getUniqueId());
        AccueilConfig c = plugin.settings().accueil();
        AccueilConfig.Step st = s != null && tutorialActive(s.state, c) ? currentStep(s.state, c) : null;
        if (st != null) {
            stalls.remove(p.getUniqueId());
            title(p, st);
        }
    }

    /** Un dialogue ou un menu est à l'écran : ni titre derrière lui, ni relance par-dessus. */
    private static boolean reading(Player p) {
        org.bukkit.event.inventory.InventoryType open = p.getOpenInventory().getType();
        return p.getPersistentDataContainer().has(WINDOW)
                || open != org.bukkit.event.inventory.InventoryType.CRAFTING && open != org.bukkit.event.inventory.InventoryType.CREATIVE;
    }

    /** Le joueur est là où l'étape se fait (« ici-si »), ou elle se fait partout. */
    private static boolean here(AccueilConfig.Step st, Resolver r) {
        return st.hereIf().stream().allMatch(expr -> Condition.test(expr, r));
    }

    /**
     * Titre et sous-titre de l'étape, avec la vraie touche du joueur ; rien si elle n'en a pas. Une fenêtre est ouverte : il
     * attend qu'elle se ferme, au lieu de s'écrire derrière.
     */
    private void title(Player p, AccueilConfig.Step st) {
        if (reading(p)) {
            waitingTitles.put(p.getUniqueId(), st.id());
            return;
        }
        waitingTitles.remove(p.getUniqueId());
        int delay = plugin.settings().accueil().tutorial().titleDelay();
        titleUntil.put(p.getUniqueId(), System.currentTimeMillis() + delay * 50L + TITLE_MILLIS);
        if (delay == 0) {
            show(p, st);
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Sessions.Session s = p.isOnline() ? plugin.sessions().get(p.getUniqueId()) : null;
            if (s == null || currentStep(s.state, plugin.settings().accueil()) != st) {
                return;
            }
            if (reading(p)) {
                waitingTitles.put(p.getUniqueId(), st.id());
            } else {
                show(p, st);
            }
        }, delay);
    }

    private void show(Player p, AccueilConfig.Step st) {
        boolean away = !st.subtitleAway().isEmpty() && !here(st, Placeholders.of(p));
        long settling = away ? plugin.arrivee().settling(p.getUniqueId()) : 0;
        if (settling > 0) {
            // téléporté à l'instant, peut-être en deux fois (l'île d'un ami) : « allez là-bas » attend de savoir où il arrive
            waitingTitles.put(p.getUniqueId(), st.id());
            notBefore.put(p.getUniqueId(), System.currentTimeMillis() + settling);
            return;
        }
        String subtitle = away ? st.subtitleAway() : st.subtitle();
        if (!st.title().isEmpty() || !subtitle.isEmpty()) {
            big(p, st.title(), subtitle);
        }
    }

    private static void big(Player p, String title, String subtitle) {
        p.showTitle(net.kyori.adventure.title.Title.title(Messages.chat(p, title), Messages.chat(p, subtitle),
                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(300), java.time.Duration.ofMillis(3500),
                        java.time.Duration.ofMillis(700))));
    }

    /** Encore au spawn, son île se prépare (« attente-si », plusieurs nouveaux à la fois) : il le lit, et les titres patientent. */
    private boolean awaitsIsland(Player p, Sessions.Session s, AccueilConfig c, Resolver r) {
        AccueilConfig.Arrival a = c.arrival();
        if (a == null || s.state.arrived || a.waitIf().isEmpty() || !a.waitIf().stream().allMatch(expr -> Condition.test(expr, r))) {
            return false;
        }
        plugin.arrivee().waiting(p, a);
        return true;
    }

    /**
     * Relances d'un joueur qui n'avance plus dans son étape. Le temps ne compte ni pendant l'AFK, ni pendant la descente vers
     * l'île ; la moindre avancée remet tout à zéro.
     */
    private void nudge(Player p, AccueilConfig c, AccueilConfig.Step st, OptionalDouble raw, Resolver r, long now, boolean paused) {
        if (st.nudges().isEmpty()) {
            return;
        }
        Stall stall = stalls.computeIfAbsent(p.getUniqueId(), id -> new Stall());
        double value = raw.isPresent() ? raw.getAsDouble() : 0;
        if (!stall.step.equals(st.id()) || value != stall.raw) {
            stall.step = st.id();
            stall.raw = value;
            stall.millis = 0;
            stall.sent = 0;
            stall.seen = now;
            // le titre de la nouvelle étape vient de partir (begin) : il ne se remontre pas comme pour un joueur « revenu »
            stall.away = false;
            return;
        }
        boolean counts = c.stay().countIf().isEmpty() || Condition.test(c.stay().countIf(), r);
        long passed = now - stall.seen;
        stall.seen = now;
        if (!counts || paused || plugin.arrivee().landing(p) || passed > 10_000 || reading(p)) {
            return;
        }
        boolean away = !here(st, r);
        if (stall.away && !away) {
            // revenu là où l'étape se fait : ce qu'il faut y faire se remontre
            stall.away = false;
            stall.millis = 0;
            stall.sent = 0;
            title(p, st);
            return;
        }
        stall.away = away;
        stall.millis += passed;
        while (stall.sent < st.nudges().size() && stall.millis >= st.nudges().get(stall.sent).seconds() * 1000L) {
            String action = st.nudges().get(stall.sent++).action();
            if (action.equals("titre") || away && action.startsWith("barre ")) {
                title(p, st);
            } else if (action.startsWith("barre ")) {
                p.sendActionBar(Messages.chat(p, action.substring(6)));
            } else {
                plugin.runCommands(p, List.of(action));
            }
        }
    }

    void hideAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            hide(stayBars, p);
            hide(tomorrowBars, p);
            hide(tutoBars, p);
        }
    }

    /** À chaque tick : un vingtième des joueurs (cadeaux), et ceux dont la barre du tutoriel a son tour. */
    void tick() {
        ticks++;
        if (ticks % 20 == 0) {
            seconds++;
        }
        AccueilConfig c = plugin.settings().accueil();
        LocalDate today = null;
        long now = System.currentTimeMillis();
        int barTicks = c.tutorial().barTicks();
        for (Player p : Bukkit.getOnlinePlayers()) {
            int slot = p.getEntityId() + ticks;
            boolean second = slot % 20 == 0;
            boolean bar = slot % barTicks == 0;
            if (!second && !bar) {
                continue;
            }
            Sessions.Session s = plugin.sessions().get(p.getUniqueId());
            if (s == null || s.state.firstDay == null) {
                continue;
            }
            boolean check = second && seconds % c.tutorial().checkSeconds() == 0;
            if (check) {
                checkStillNeeded(p, s.state, c);
            }
            if (second && s.state.firstMove == null && !c.tutorial().firstMove().isEmpty() && tutorialActive(s.state, c)) {
                s.state.tutoSeconds++;
                s.dirty = true;
                if (check) {
                    Resolver r = Placeholders.of(p);
                    if (c.tutorial().firstMove().stream().allMatch(expr -> Condition.test(expr, r))) {
                        s.state.firstMove = s.state.tutoSeconds;
                    }
                }
            }
            if (second) {
                Long calm = ending.get(p.getUniqueId());
                if (calm != null && now >= calm && !reading(p)) {
                    ending.remove(p.getUniqueId());
                    afterEnd(p, s, c);
                }
                plugin.arrivee().learning(p, learning(p.getUniqueId(), s.state, c));
            }
            if (bar || check) {
                tickTutorial(p, s, c, now, check);
            }
            if (!second) {
                continue;
            }
            if (today == null) {
                today = plugin.today();
            }
            tickStay(p, s, c, today);
            Long until = tomorrowUntil.get(p.getUniqueId());
            if (until != null && until > now && c.enabled()) {
                show(tomorrowBars, p, plugin.messages().text("accueil.barre-demain", "gain", c.tomorrow().text()),
                        1f, c.tomorrow().color());
            } else {
                tomorrowUntil.remove(p.getUniqueId());
                hide(tomorrowBars, p);
            }
        }
    }

    private void tickStay(Player p, Sessions.Session s, AccueilConfig c, LocalDate today) {
        if (!stayActive(s.state, c, today)) {
            hide(stayBars, p);
            return;
        }
        AccueilConfig.Stay st = c.stay();
        Resolver r = Placeholders.of(p);
        boolean counts = st.countIf().isEmpty() || Condition.test(st.countIf(), r);
        if (counts) {
            s.state.staySeconds++;
            s.dirty = true;
        }
        int total = st.minutes() * 60;
        int left = total - s.state.staySeconds;
        if (left > 0 && !st.barInTutorial() && learning(p.getUniqueId(), s.state, c)) {
            // une seule barre à la fois pour un débutant : le temps restant se lit ailleurs (%shguide_accueil_temps%)
            hide(stayBars, p);
            return;
        }
        if (left > 0) {
            String key = counts ? "accueil.barre-rester" : "accueil.barre-rester-pause";
            show(stayBars, p, plugin.messages().text(key, "gain", st.text(), "temps", clock(left)),
                    Math.min(1f, s.state.staySeconds / (float) total), st.color());
            return;
        }
        giveStay(p, s, c, today, "accueil-rester");
    }

    /** Le cadeau de bienvenue attend chez Jake : les minutes sont passées, ou le tutoriel en a besoin. */
    private void giveStay(Player p, Sessions.Session s, AccueilConfig c, LocalDate today, String message) {
        AccueilConfig.Stay st = c.stay();
        s.state.welcome.add("rester");
        s.state.pending.add("accueil:rester");
        s.dirty = true;
        hide(stayBars, p);
        Messages m = plugin.messages();
        if (!m.text("chat." + message).isBlank()) {
            m.send(p, message, "gain", st.text(), "minutes", Integer.toString(st.minutes()));
            m.sendClickable(p, "retour.bouton-cadeau", "guide recompenses");
        }
        plugin.sound(p, "cadeau");
        // pendant le tutoriel, une consigne à la fois : l'annonce attend la fin (finish)
        if (!learning(p.getUniqueId(), s.state, c)) {
            announceTomorrow(p, s, c, today);
        }
        plugin.moments().fire(p, Moments.CADEAU_PRET, Map.of("cadeaux", Integer.toString(s.state.pending.size())));
    }

    private void announceTomorrow(Player p, Sessions.Session s, AccueilConfig c, LocalDate today) {
        AccueilConfig.Tomorrow t = c.tomorrow();
        if (t.commands().isEmpty() || daysSinceFirst(s.state, today) != 0) {
            return;
        }
        plugin.messages().send(p, "accueil-demain-annonce", "gain", t.text());
        if (t.barSeconds() > 0) {
            tomorrowUntil.put(p.getUniqueId(), System.currentTimeMillis() + t.barSeconds() * 1000L);
        }
    }

    /**
     * Barre du tutoriel : elle se remplit à chaque action de l'étape, reste pleine un moment quand l'étape est faite,
     * puis repart de 0 à la suivante. Les conditions de l'étape sont relues à « verification-secondes », et dès que la
     * barre est pleine ou n'est plus lisible (une quête finie n'a plus d'avancée).
     */
    private void tickTutorial(Player p, Sessions.Session s, AccueilConfig c, long now, boolean check) {
        UUID id = p.getUniqueId();
        Long full = tutoFullUntil.get(id);
        if (full != null && now < full) {
            return;
        }
        tutoFullUntil.remove(id);
        AccueilConfig.Step st = tutorialActive(s.state, c) ? currentStep(s.state, c) : null;
        if (st == null) {
            hide(tutoBars, p);
            // étapes retirées de la config : plus rien à faire, le tutoriel se termine
            if (check && tutorialActive(s.state, c)) {
                finish(p, s, c);
            }
            return;
        }
        String waiting = waitingTitles.get(id);
        if (waiting != null && !reading(p) && now >= notBefore.getOrDefault(id, 0L)) {
            notBefore.remove(id);
            waitingTitles.remove(id);
            if (waiting.equals(st.id())) {
                title(p, st);
            }
        }
        Resolver r = Placeholders.of(p);
        begin(p, s, st, r);
        OptionalDouble raw = EtapeProgres.raw(st, r);
        if ((check || raw.isEmpty() || raw.getAsDouble() >= 1) && checkStep(p, s, c, st, r, now)) {
            return;
        }
        if (check) {
            nudge(p, c, st, raw, r, now, awaitsIsland(p, s, c, r));
        }
        float shown = 0f;
        if (raw.isPresent()) {
            if (s.state.tutoBase == null) {
                s.state.tutoBase = raw.getAsDouble();
                s.dirty = true;
            }
            shown = EtapeProgres.since(raw.getAsDouble(), s.state.tutoBase);
        } else if (tutoBars.get(id) != null) {
            shown = tutoBars.get(id).bar.progress();
        }
        showStep(p, c, st, stepNumber(s.state, c), shown, raw);
    }

    /** L'étape devient celle du joueur : sa barre partira de l'avancée d'aujourd'hui, et « debut » est lancé. */
    private void begin(Player p, Sessions.Session s, AccueilConfig.Step st, Resolver r) {
        if (st.id().equals(s.state.tutoStarted)) {
            return;
        }
        s.state.tutoStarted = st.id();
        OptionalDouble raw = EtapeProgres.raw(st, r);
        s.state.tutoBase = raw.isPresent() ? raw.getAsDouble() : null;
        s.dirty = true;
        plugin.runCommands(p, st.start());
        AccueilConfig c = plugin.settings().accueil();
        LocalDate today = plugin.today();
        // l'étape demande ce cadeau : il vient même à un joueur revenu longtemps après son premier jour
        if (st.id().equals(c.stay().fromStep()) && !s.state.welcome.contains("rester") && !c.stay().commands().isEmpty()) {
            giveStay(p, s, c, today, "accueil-tutoriel");
        }
        if (notBefore.containsKey(p.getUniqueId())) {
            waitingTitles.put(p.getUniqueId(), st.id());
            return;
        }
        // le tout premier titre attend que le joueur soit posé sur son île (landed)
        if (!plugin.arrivee().landing(p) && (s.state.arrived || c.arrival() == null)) {
            title(p, st);
        }
    }

    /** Vrai si l'étape vient d'être faite : barre pleine, récompense, messages, et l'étape suivante commence. */
    private boolean checkStep(Player p, Sessions.Session s, AccueilConfig c, AccueilConfig.Step st, Resolver r, long now) {
        if (!st.skipIf().isEmpty() && st.skipIf().stream().allMatch(cond -> Condition.test(cond, r))) {
            s.state.tutoDone.add(st.id());
            // enregistrée avant sa récompense, ici comme plus bas et à la fin : un arrêt brutal ne la redonne pas
            plugin.sessions().saveNow(p);
            plugin.runCommands(p, st.reward());
            plugin.runCommands(p, st.skipCommands());
            AccueilConfig.Step after = currentStep(s.state, c);
            if (after == null) {
                finish(p, s, c);
            } else {
                begin(p, s, after, r);
            }
            return true;
        }
        for (String cond : st.doneIf()) {
            if (!Condition.test(cond, r)) {
                plugin.fleche().setTarget(p, s.state.arrowOff ? null : target(st, r), st.targetName());
                return false;
            }
        }
        Messages m = plugin.messages();
        int total = c.tutorial().steps().size();
        int n = stepNumber(s.state, c);
        s.state.tutoDone.add(st.id());
        plugin.sessions().saveNow(p);
        showStep(p, c, st, n, 1f, OptionalDouble.of(1));
        tutoFullUntil.put(p.getUniqueId(), now + c.tutorial().fullTicks() * 50L);
        p.clearTitle();
        plugin.runCommands(p, st.reward());
        String gain = st.rewardText().isEmpty() ? "" : m.text("chat.tutoriel-gain", "texte", st.rewardText());
        m.send(p, "tutoriel-etape", "n", Integer.toString(n), "total", Integer.toString(total),
                "texte", st.text(), "gain", gain);
        stalls.remove(p.getUniqueId());
        plugin.sound(p, "etape");
        plugin.moments().fire(p, Moments.ETAPE_FAITE, Map.of("etape", st.id(), "numero", Integer.toString(n), "total", Integer.toString(total)));
        plugin.fleche().setTarget(p, null, "");
        AccueilConfig.Step next = currentStep(s.state, c);
        if (next == null) {
            finish(p, s, c);
            return true;
        }
        m.send(p, "tutoriel-suivante", "n", Integer.toString(n + 1), "total", Integer.toString(total),
                "texte", next.text());
        if (st.pause() > 0) {
            notBefore.put(p.getUniqueId(), now + st.pause() * 1000L);
        }
        begin(p, s, next, r);
        // le panneau de droite et le menu montrent la nouvelle étape tout de suite, sans attendre la prochaine vérification
        plugin.sessions().refresh(p);
        return true;
    }

    /** La barre, encore pleine, s'efface avec « barre-pleine-ticks ». */
    private void finish(Player p, Sessions.Session s, AccueilConfig c) {
        s.state.tutoFinished = true;
        plugin.sessions().saveNow(p);
        AccueilConfig.Tutorial t = c.tutorial();
        plugin.fleche().setTarget(p, null, "");
        if (t.calm() > 0) {
            // posé avant les commandes : les autres plugins voient encore le tutoriel, et se taisent
            ending.put(p.getUniqueId(), System.currentTimeMillis() + t.calm() * 1000L);
        }
        plugin.runCommands(p, t.end());
        if (!t.endTitle().isEmpty() || !t.endSubtitle().isEmpty()) {
            endTitle(p, t, Math.max(1, t.titleDelay()), 0);
        }
        plugin.messages().send(p, "tutoriel-fini");
        plugin.sound(p, "tutoriel-fin");
        plugin.moments().fire(p, Moments.TUTORIEL_FINI, Map.of());
        if (t.calm() == 0) {
            afterEnd(p, s, c);
        }
    }

    /** Le grand titre de la fin, dès que l'écran est libre ; plus de 4 secondes après, la dernière fenêtre le dit déjà. */
    private void endTitle(Player p, AccueilConfig.Tutorial t, int delay, int waited) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || waited > 80) {
                return;
            }
            if (reading(p)) {
                endTitle(p, t, 5, waited + 5);
            } else {
                big(p, t.endTitle(), t.endSubtitle());
            }
        }, delay);
    }

    /** « fin-ensuite » et l'annonce du cadeau de demain : la fin du tutoriel est lue, sa fenêtre est refermée. */
    private void afterEnd(Player p, Sessions.Session s, AccueilConfig c) {
        plugin.runCommands(p, c.tutorial().endAfter());
        if (s.state.welcome.contains("rester")) {
            announceTomorrow(p, s, c, plugin.today());
        }
        plugin.sessions().refresh(p);
    }

    private void showStep(Player p, AccueilConfig c, AccueilConfig.Step st, int n, float progress, OptionalDouble raw) {
        Messages m = plugin.messages();
        String count = !st.counted() || raw.isEmpty() ? "" : m.text("accueil.barre-tutoriel-compteur",
                "fait", Integer.toString(EtapeProgres.count(st, raw.getAsDouble())), "sur", Integer.toString((int) st.over()));
        show(tutoBars, p, m.text("accueil.barre-tutoriel", "n", Integer.toString(n),
                "total", Integer.toString(c.tutorial().steps().size()), "texte", st.text()) + count, progress, c.tutorial().color());
    }

    /** Cible de l'étape après les placeholders ; null si elle n'en a pas ou si elle est illisible. */
    static Location target(AccueilConfig.Step st, Resolver r) {
        return st.target().isBlank() ? null : Fleche.place(r.resolve(st.target()));
    }

    private void show(Map<UUID, Bar> bars, Player p, String text, float progress, BossBar.Color color) {
        Bar shown = bars.get(p.getUniqueId());
        float clamped = Math.max(0f, Math.min(1f, progress));
        if (shown == null) {
            shown = new Bar(BossBar.bossBar(Messages.chat(p, text), clamped, color, BossBar.Overlay.PROGRESS), text);
            bars.put(p.getUniqueId(), shown);
            p.showBossBar(shown.bar);
            return;
        }
        if (!text.equals(shown.text)) {
            shown.bar.name(Messages.chat(p, text));
            shown.text = text;
        }
        shown.bar.progress(clamped);
        shown.bar.color(color);
    }

    private static void hide(Map<UUID, Bar> bars, Player p) {
        Bar shown = bars.remove(p.getUniqueId());
        if (shown != null) {
            p.hideBossBar(shown.bar);
        }
    }
}
