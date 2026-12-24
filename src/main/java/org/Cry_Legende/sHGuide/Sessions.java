package org.Cry_Legende.sHGuide;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/** Joueurs connectés : chargement, vérification régulière, retours visibles (messages, sons) et sauvegardes. */
final class Sessions implements Listener {

    private static final long SAVE_EVERY_MILLIS = 60_000;
    private static final long RECENT_MILLIS = 1_000;
    /** Joueurs vérifiés par tick après une annonce : 200 joueurs sont à jour en une seconde, sans tous les vérifier dans le même tick. */
    private static final int CATCH_UP_PER_TICK = 10;
    /** Attente avant de relire le guide d'un joueur quand la base n'a pas répondu. */
    private static final int RETRY_SECONDS = 10;

    static final class Session {
        PlayerState state;
        Programme.Tick last;
        long checkedAt;
        final Lecteur reader = new Lecteur(System::currentTimeMillis);
        Objectives.Choice objective;
        /** Nouveautés sorties depuis la dernière venue (dialogue de retour). */
        List<Nouveautes.Entree> news = List.of();
        /** Revenu après une absence, et n'a pas encore ouvert Jake. */
        boolean back;
        /** Le retour guidé va s'afficher, ou vient de le faire : le bloc « Pendant votre absence » attend de savoir ce qu'il a dit. */
        boolean returning;
        /** Le retour guidé a déjà montré les lignes de « Pendant votre absence ». */
        volatile boolean absenceTold;
        /** Textes calculés à chaque vérification, lus tels quels par les placeholders. */
        String shortObjective = "";
        String scoreboardLine = "";
        String alert = "";
        int unread;
        boolean dirty;
        long lastSave;
        long joinedAt = System.currentTimeMillis();
    }

    private final SHGuide plugin;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    /** Dernière venue gardée par le serveur, lue avant que la connexion ne la remplace. */
    private final Map<UUID, Long> serverLastSeen = new ConcurrentHashMap<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> new Thread(r, "SHGuide-SQL"));
    /** Joueurs à vérifier tout de suite (une annonce vient de changer l'objectif de tous), quelques-uns par tick. */
    private final ArrayDeque<UUID> catchUp = new ArrayDeque<>();
    private int cursor;
    private int ticks;
    private double due;

    Sessions(SHGuide plugin) {
        this.plugin = plugin;
    }

    Session get(UUID id) {
        return sessions.get(id);
    }

    /** Premier contact avec la base, hors du fil principal ; la console dit pourquoi elle ne répond pas. */
    void checkStore() {
        io.execute(() -> {
            try {
                plugin.store().check();
            } catch (SQLException e) {
                plugin.getLogger().severe("Base de données injoignable, le guide de chaque joueur se chargera dès qu'elle répondra : " + cause(e));
            }
        });
    }

    /** Le vrai motif : l'attente d'une connexion ne dit que « délai dépassé », la dernière erreur du serveur est dans sa cause. */
    private static String cause(SQLException e) {
        return e.getCause() == null ? e.getMessage() : e.getCause().getMessage();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() == AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            serverLastSeen.put(e.getUniqueId(), Bukkit.getOfflinePlayer(e.getUniqueId()).getLastSeen());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        load(e.getPlayer());
        plugin.absence().onJoin(e.getPlayer());
    }

    /**
     * Charge le guide du joueur hors du fil principal, puis ouvre sa session. Aussi appelée au démarrage. Une base qui ne répond pas
     * est relue tant que le joueur est là : sans cela, un nouveau perdrait son accueil pour toujours (à sa visite suivante, il n'est
     * plus nouveau).
     */
    void load(Player p) {
        UUID id = p.getUniqueId();
        String name = p.getName();
        // Faux pendant toute la première session, même après un rechargement du plugin.
        boolean firstVisit = !p.hasPlayedBefore();
        io.execute(() -> {
            PlayerState stored;
            try {
                stored = plugin.store().load(id);
            } catch (SQLException ex) {
                plugin.getLogger().warning("Lecture du guide de " + name + " impossible, nouvel essai dans " + RETRY_SECONDS + " s : " + cause(ex));
                plugin.syncLater(() -> {
                    if (Bukkit.getPlayer(id) == p) {
                        load(p);
                    }
                }, RETRY_SECONDS * 20L);
                return;
            } catch (RuntimeException ex) {
                plugin.getLogger().log(Level.WARNING, "Guide de " + name + " illisible dans la base", ex);
                return;
            }
            PlayerState state = stored == null ? PlayerState.fresh(name) : stored;
            state.name = name;
            Long seen = serverLastSeen.remove(id);
            if (stored == null && seen != null) {
                Retour.seedLastSeen(state, seen, plugin.settings().zone());
            }
            if (stored == null && firstVisit && plugin.settings().accueil().enabled()) {
                state.firstDay = plugin.today().toString();
            }
            plugin.sync(() -> {
                // le même joueur, pas celui d'une reconnexion : il a sa propre lecture
                if (Bukkit.getPlayer(id) != p) {
                    return;
                }
                Session session = new Session();
                session.state = state;
                sessions.put(id, session);
                boolean back = plugin.retour().onSessionReady(p, session);
                plugin.accueil().onSessionReady(p, session, back);
                refresh(p);
            });
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        plugin.onMain(() -> {
            serverLastSeen.remove(p.getUniqueId());
            plugin.accueil().forget(p);
            plugin.annonceBarre().forget(p);
            plugin.fleche().clear(p);
            Placeholders.forget(p.getUniqueId());
            Session s = sessions.remove(p.getUniqueId());
            if (s != null) {
                s.state.lastSeen = plugin.today().toString();
                save(p.getUniqueId(), s);
            }
        });
    }

    /**
     * À chaque tick : chaque joueur est vérifié une fois par « verification-secondes », sans jamais dépasser
     * « verification-par-tick » joueurs (au-delà, chacun attend son tour).
     */
    void tick() {
        for (int n = 0; n < CATCH_UP_PER_TICK && !catchUp.isEmpty(); n++) {
            Player p = Bukkit.getPlayer(catchUp.poll());
            if (p != null) {
                refresh(p);
            }
        }
        int count = Bukkit.getOnlinePlayers().size();
        if (count > 0) {
            due = Math.min(plugin.settings().checkPerTick(), due + count / (20.0 * plugin.settings().checkSeconds()));
            if (due >= 1) {
                List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
                for (; due >= 1; due--) {
                    cursor = (cursor + 1) % online.size();
                    refresh(online.get(cursor));
                }
            }
        }
        if (++ticks % 20 != 0) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Session> en : sessions.entrySet()) {
            Session s = en.getValue();
            if (s.dirty && now - s.lastSave > SAVE_EVERY_MILLIS) {
                save(en.getKey(), s);
            }
        }
    }

    /** Tous les joueurs connectés sont vérifiés dans les ticks qui viennent (l'annonce d'un event change leur objectif). */
    void refreshAllSoon() {
        catchUp.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            catchUp.add(p.getUniqueId());
        }
    }

    /** Met à jour le programme et l'objectif du joueur maintenant ; null si son guide n'est pas chargé. */
    Programme.Tick refresh(Player p) {
        return refresh(p, false);
    }

    /** « now » : relit aussi les placeholders coûteux (placeholders-lents). */
    private Programme.Tick refresh(Player p, boolean now) {
        Session s = sessions.get(p.getUniqueId());
        if (s == null) {
            return null;
        }
        Settings cfg = plugin.settings();
        Messages m = plugin.messages();
        Resolver r = s.reader.with(Placeholders.of(p), cfg.slowPlaceholders(), now);
        LocalDate today = plugin.today();
        boolean canBaseline = System.currentTimeMillis() - s.joinedAt >= cfg.joinDelaySeconds() * 1000L;
        int giftsBefore = s.state.pending.size();
        Programme.Tick t = Programme.update(s.state, cfg, r, today, canBaseline);
        s.last = t;
        s.checkedAt = System.currentTimeMillis();
        if (t.dirty()) {
            s.dirty = true;
        }
        if (!t.newlyCompleted()) {
            int left = (int) t.tasks().stream().filter(v -> !v.done()).count();
            for (Programme.TaskView v : t.newlyDone()) {
                String reste = left == 1 ? m.text("chat.reste-une") : m.text("chat.reste-plusieurs", "n", Integer.toString(left));
                m.send(p, "tache-faite", "tache", v.text(), "reste", reste);
                plugin.sound(p, v.def().reward().isEmpty() ? "tache" : "tache-recompense");
            }
        } else {
            m.send(p, "programme-complet");
            plugin.sound(p, "programme");
        }
        long time = System.currentTimeMillis();
        Annonces.Active a = plugin.annonces().current(time, cfg.annonceBeforeMinutes(), cfg.annonceGraceMinutes());
        Annonces.Active shown = a == null ? null : new Annonces.Active(Annonces.label(a, time,
                m.text("objectif.annonce-bientot"), m.text("objectif.annonce-commence")), a.click(), a.startMillis());
        Map<String, String> tokens = new HashMap<>(Objectives.tokens(t.tasks(), !s.state.pending.isEmpty(), shown,
                cfg.nearRatio(), m.text("objectif.presque")));
        tokens.put("joueur", p.getName());
        AccueilConfig ac = cfg.accueil();
        AccueilConfig.Step step = Accueil.tutorialActive(s.state, ac) ? Accueil.currentStep(s.state, ac) : null;
        tokens.put("tuto", step == null ? "non" : "oui");
        tokens.put("tuto_texte", step == null ? "" : Touches.plain(step.text()));
        tokens.put("tuto_clic", step == null ? "" : step.click());
        tokens.put("tuto_description", step == null ? "" : String.join("\n", step.lore()));
        tokens.put("tuto_n", step == null ? "" : Integer.toString(Accueil.stepNumber(s.state, ac)));
        tokens.put("tuto_total", Integer.toString(ac.tutorial().steps().size()));
        s.objective = Objectives.pick(cfg.objectives(), tokens, r);
        plugin.pointToObjective(p, s);
        view(p, s);
        // après le calcul : les placeholders lus par les commandes (récompenses de tâche, moments) montrent déjà le nouvel état
        List<Programme.TaskView> rewarded = Moments.rewarded(t);
        if (!rewarded.isEmpty()) {
            // la tâche faite est enregistrée avant que sa récompense parte : un arrêt brutal ne la relance pas
            save(p.getUniqueId(), s);
            plugin.moments().reward(p, rewarded);
        }
        plugin.moments().fire(p, Moments.after(s.state, giftsBefore, t, today));
        return t;
    }

    /** Pour un écran : tout est relu, sauf si la dernière vérification date de moins d'une seconde (d'un écran à l'autre). */
    Programme.Tick recent(Player p) {
        Session s = sessions.get(p.getUniqueId());
        return s != null && s.last != null && System.currentTimeMillis() - s.checkedAt < RECENT_MILLIS ? s.last : refresh(p, true);
    }

    /** Recalcule ce que lisent les placeholders : objectif court, ligne du scoreboard, alerte au-dessus de Jake. */
    void view(Player p, Session s) {
        Settings cfg = plugin.settings();
        Messages m = plugin.messages();
        LocalDate today = plugin.today();
        s.shortObjective = s.objective == null ? m.text("objectif.aucun") : s.objective.shortText(cfg.objectiveMax());
        s.unread = plugin.nouveautes().unreadCount(s.state, today, cfg.newsRecentDays());
        if (s.last == null) {
            return;
        }
        int total = s.last.tasks().size();
        long done = s.last.tasks().stream().filter(Programme.TaskView::done).count();
        int serie = Streak.display(s.state, today);
        AccueilConfig ac = cfg.accueil();
        Map<String, String> tk = new HashMap<>();
        tk.put("joueur", p.getName());
        tk.put("faites", Long.toString(done));
        tk.put("total", Integer.toString(total));
        tk.put("serie", Integer.toString(serie));
        tk.put("cadeaux", Integer.toString(s.state.pending.size()));
        tk.put("nouveautes", Integer.toString(s.unread));
        tk.put("tuto_n", Integer.toString(Accueil.stepNumber(s.state, ac)));
        tk.put("tuto_total", Integer.toString(ac.tutorial().steps().size()));
        Texte.Contexte c = new Texte.Contexte(tk, Map.of(), Map.of(), text -> text, plugin.menus().bar());
        String line = Accueil.tutorialActive(s.state, ac) ? "scoreboard.tutoriel"
                : !s.state.pending.isEmpty() ? "scoreboard.cadeau" : serie > 0 ? "scoreboard.serie" : "scoreboard.taches";
        s.scoreboardLine = Texte.line(m.text(line), c);
        String alert = !s.state.pending.isEmpty() ? "alerte.cadeau" : s.unread > 0 ? "alerte.nouveautes"
                : !today.toString().equals(s.state.alertSeen) ? "alerte.taches" : "";
        s.alert = alert.isEmpty() ? "" : Texte.line(m.text(alert), c);
    }

    /**
     * Lignes du retour guidé : ce qui s'est passé pendant l'absence, nouveautés depuis la dernière venue, cadeau qui attend,
     * objectif (messages.yml, retour.lignes).
     */
    List<String> returnText(Player p, Session s) {
        Settings cfg = plugin.settings();
        int shown = Math.min(cfg.newsMax(), s.news.size());
        List<String> list = new ArrayList<>();
        for (Nouveautes.Entree n : s.news.subList(0, shown)) {
            list.add(plugin.messages().text("retour.nouveaute", "titre", n.title()));
        }
        Map<String, String> tk = new HashMap<>();
        tk.put("joueur", p.getName());
        tk.put("nouveautes", Integer.toString(s.news.size()));
        tk.put("autres", Integer.toString(s.news.size() - shown));
        tk.put("cadeaux", Integer.toString(s.state.pending.size()));
        List<String> template = plugin.messages().lines("retour.lignes");
        List<String> away = template.stream().anyMatch(line -> line.contains("{absence_liste}"))
                ? plugin.absence().lines(p).stream().map(Absence.Line::template).toList() : List.of();
        tk.put("absence", Integer.toString(away.size()));
        if (s.back && !away.isEmpty()) {
            s.absenceTold = true;
        }
        Objectives.Choice o = s.objective;
        tk.put("objectif", o == null ? plugin.messages().text("objectif.aucun") : o.todo().isEmpty() ? o.text() : o.todo());
        return Texte.lines(template, new Texte.Contexte(tk, Map.of(),
                Map.of("nouveautes_liste", list, "absence_liste", away), Placeholders.of(p), plugin.menus().bar()));
    }

    /** Écrit l'état du joueur sans attendre (cadeaux retirés : un arrêt brutal ne les redonne pas). */
    void saveNow(Player p) {
        Session s = sessions.get(p.getUniqueId());
        if (s != null) {
            save(p.getUniqueId(), s);
        }
    }

    void markDirty(Player p) {
        Session s = sessions.get(p.getUniqueId());
        if (s != null) {
            s.dirty = true;
        }
    }

    /** Photographie l'état en JSON (le fil principal continue de le modifier) et l'écrit hors du fil principal, dans l'ordre. */
    private void save(UUID id, Session s) {
        s.dirty = false;
        s.lastSave = System.currentTimeMillis();
        String name = s.state.name;
        String json = GuideStore.toJson(s.state);
        io.execute(() -> {
            try {
                plugin.store().save(id, name, json);
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "Sauvegarde du guide de " + name + " impossible", ex);
            }
        });
    }

    /** Arrêt : tout est écrit avant de fermer la base. */
    void saveAll() {
        for (Map.Entry<UUID, Session> en : sessions.entrySet()) {
            en.getValue().state.lastSeen = plugin.today().toString();
            save(en.getKey(), en.getValue());
        }
        io.shutdown();
        try {
            if (!io.awaitTermination(10, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("Sauvegardes du guide pas terminées après 10 s.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
