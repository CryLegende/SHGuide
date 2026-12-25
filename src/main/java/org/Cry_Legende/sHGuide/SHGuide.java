package org.Cry_Legende.sHGuide;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.Cry_Legende.socle.FichierConfig;
import org.Cry_Legende.socle.Icones;
import org.Cry_Legende.socle.NomsJeu;
import org.Cry_Legende.socle.Socle;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/** Jake, le guide du joueur : objectif du moment, tâches du jour, récompenses, nouveautés, retour guidé, accueil. */
public final class SHGuide extends JavaPlugin {

    /**
     * Sections de contenu de config.yml et menus.yml : les entrées d'exemple du jar n'y sont jamais ajoutées (les autres
     * options nouvelles du jar sont ajoutées seules aux fichiers du serveur).
     */
    private static final String[] CONTENUS_CONFIG = {"programme.taches", "programme.tournantes", "programme.recompenses-du-jour",
            "serie.paliers", "serie.gains", "objectifs", "annonce-barre.sur-place", "fleches", "accueil", "touches", "touches-bedrock"};
    private static final String[] CONTENUS_MENUS = {"menus", "cadre.accents"};
    private static final String NEWS = "nouveautes.yml";

    /** Les quatre fichiers, lus ensemble : un reload les remplace tous d'un coup, ou aucun. */
    private record Files(Settings settings, MenusConfig menus, Nouveautes nouveautes, Messages messages) {
    }

    private volatile Files files;
    private Thread mainThread;
    private HikariDataSource pool;
    private GuideStore store;
    private Sessions sessions;
    private Retour retour;
    private Accueil accueil;
    private Fleche fleche;
    private Arrivee arrivee;
    private AnnonceBarre annonceBarre;
    private Absence absence;
    private Origine origine;
    private Question question;
    private NewcomersView newcomers;
    private final Annonces annonces = new Annonces();
    private final Moments moments = new Moments(this);
    private GuideExpansion expansion;

    @Override
    public void onEnable() {
        Socle.demarrer(this);
        if (!new File(getDataFolder(), NEWS).exists()) {
            saveResource(NEWS, false);
        }
        mainThread = Thread.currentThread();
        try {
            use(readFiles(true));
        } catch (InvalidFile e) {
            getLogger().severe(e.name + " invalide, SHGuide s'arrête : " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        Settings.DbConfig db = settings().db();
        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl("jdbc:mariadb://" + db.host() + ":" + db.port() + "/" + db.database());
        hc.setUsername(db.user());
        hc.setPassword(db.password());
        hc.setDriverClassName("org.mariadb.jdbc.Driver");
        hc.setMaximumPoolSize(3);
        hc.setPoolName("SHGuide");
        // une base pas encore prête au démarrage n'éteint pas le guide pour la journée : elle sert dès qu'elle répond
        hc.setInitializationFailTimeout(-1);
        try {
            pool = new HikariDataSource(hc);
        } catch (RuntimeException e) {
            getLogger().severe("Section base-de-donnees de config.yml inutilisable, SHGuide s'arrête : " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        store = new GuideStore(pool);
        sessions = new Sessions(this);
        sessions.checkStore();
        retour = new Retour(this);
        accueil = new Accueil(this);
        fleche = new Fleche(this);
        arrivee = new Arrivee(this);
        annonceBarre = new AnnonceBarre(this);
        absence = new Absence(this);
        origine = new Origine(this);
        question = new Question(this);
        newcomers = new NewcomersView(this);
        getServer().getPluginManager().registerEvents(sessions, this);
        getServer().getPluginManager().registerEvents(new GuideMenu.Listener(this), this);
        getServer().getPluginManager().registerEvents(origine, this);
        getServer().getPluginManager().registerEvents(arrivee, this);
        getServer().getPluginManager().registerEvents(fleche, this);
        getServer().getPluginManager().registerEvents(question, this);
        getServer().getPluginManager().registerEvents(newcomers, this);
        GuideCommands commands = new GuideCommands(this);
        for (String name : List.of("guide", "shguide")) {
            PluginCommand command = getCommand(name);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
        expansion = new GuideExpansion(this);
        expansion.register();
        Bukkit.getScheduler().runTaskTimer(this, sessions::tick, 20L, 1L);
        Bukkit.getScheduler().runTaskTimer(this, accueil::tick, 20L, 1L);
        Bukkit.getScheduler().runTaskTimer(this, annonceBarre::tick, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, fleche::tick, 1L, 1L);
        for (Player p : Bukkit.getOnlinePlayers()) {
            sessions.load(p);
        }
    }

    @Override
    public void onDisable() {
        // les écrans ouverts ne répondraient plus aux clics
        for (Player p : Bukkit.getOnlinePlayers()) {
            Inventory top = p.getOpenInventory().getTopInventory();
            if (GuideMenu.isOurs(top) || NewcomersView.isOurs(top)) {
                p.closeInventory();
            }
        }
        if (question != null) {
            question.close();
        }
        if (expansion != null) {
            expansion.unregister();
        }
        if (fleche != null) {
            fleche.close();
        }
        if (arrivee != null) {
            arrivee.close();
        }
        if (accueil != null) {
            accueil.hideAll();
        }
        if (annonceBarre != null) {
            annonceBarre.hideAll();
        }
        if (sessions != null) {
            sessions.saveAll();
        }
        if (pool != null) {
            pool.close();
        }
    }

    /** Recharge les quatre fichiers ; si l'un est invalide, rien ne change et le message le nomme. */
    boolean reload(CommandSender sender) {
        Files next;
        try {
            next = readFiles(false);
        } catch (InvalidFile e) {
            messages().send(sender, "reload-erreur", "fichier", e.name, "erreur", e.getMessage());
            return false;
        }
        use(next);
        question.reloaded();
        messages().send(sender, "reload-ok");
        return true;
    }

    private void use(Files next) {
        files = next;
        Placeholders.keepTotals(next.settings().totalSeconds());
    }

    /** Fichier illisible ou incohérent, et lequel. */
    private static final class InvalidFile extends RuntimeException {
        private final String name;

        private InvalidFile(String name, RuntimeException cause) {
            super(String.valueOf(cause.getMessage()), cause);
            this.name = name;
        }
    }

    /**
     * « startup » : au démarrage, un fichier édité par le staff et devenu illisible n'arrête pas le guide (menus.yml et
     * messages.yml du jar à la place, nouveautés illisibles laissées de côté, section moments invalide ignorée), la console
     * le dit. Un reload, lui, refuse tout.
     */
    private Files readFiles(boolean startup) {
        List<String> momentErrors = new ArrayList<>();
        Settings s = merged("config.yml", file -> {
            file.setDefaults(sonsDuJar());
            return Settings.read(file, startup ? momentErrors : null);
        }, CONTENUS_CONFIG);
        report("config.yml", momentErrors.stream().map(e -> e + " (aucun moment ne part jusqu'au prochain /shguide reload)").toList(), startup);
        MenusConfig menus = readOrDefault("menus.yml", file -> {
            // menus.yml n'a pas le jar en valeurs par défaut : un bouton sans « brille » ne prend pas celui du jar
            file.setDefaults(new YamlConfiguration());
            return MenusConfig.read(file);
        }, startup, CONTENUS_MENUS);
        List<String> newsErrors = new ArrayList<>();
        Nouveautes news;
        try {
            news = readNews(newsErrors);
        } catch (InvalidFile e) {
            if (!startup) {
                throw e;
            }
            news = new Nouveautes(List.of());
            newsErrors.add(e.getMessage());
        }
        for (Nouveautes.Entree n : news.all()) {
            if (!Icones.existe(n.icon())) {
                newsErrors.add(n.id() + ".icone : « " + n.icon() + " » inconnue");
            }
        }
        report(NEWS, newsErrors, startup);
        Messages m = readOrDefault("messages.yml", file -> {
            file.setDefaults(resource("messages.yml"));
            return new Messages(file);
        }, startup);
        report("menus.yml", missingSlots(s, menus), startup);
        checkNames(s, menus);
        return new Files(s, menus, news, m);
    }

    /** Un objet ou un son que le jeu ne connaît pas (faute de frappe, nom changé par une mise à jour) est dit dans la console. */
    private void checkNames(Settings s, MenusConfig menus) {
        java.util.logging.Logger log = getLogger();
        s.tasks().forEach(t -> Icones.verifier(t.icon(), log, "config.yml : programme.taches." + t.id() + ".icone"));
        s.rotating().forEach(t -> Icones.verifier(t.icon(), log, "config.yml : programme.tournantes." + t.id() + ".icone"));
        s.objectives().forEach(o -> Icones.verifier(o.icon(), log, "config.yml : objectifs." + o.id() + ".icone"));
        s.sounds().forEach((key, son) -> {
            if (!son.silent()) {
                NomsJeu.son(son.name(), log, "config.yml : sons." + key);
            }
        });
        AccueilConfig a = s.accueil();
        a.tutorial().steps().forEach(st -> Icones.verifier(st.icon(), log, "config.yml : accueil.tutoriel.etapes." + st.id() + ".icone"));
        Icones.verifier(a.arrow().item(), log, "config.yml : accueil.fleche.objet");
        if (a.arrival() != null) {
            NomsJeu.son(a.arrival().sound(), log, "config.yml : accueil.arrivee.son");
        }
        menus.checkNames(log);
    }

    /** Au démarrage, les erreurs vont dans la console ; à un reload, la première l'annule. */
    private void report(String file, List<String> errors, boolean startup) {
        if (!errors.isEmpty() && !startup) {
            throw new InvalidFile(file, new IllegalArgumentException(errors.get(0)));
        }
        for (String error : errors) {
            getLogger().severe(file + " : " + error);
        }
    }

    private <T> T readOrDefault(String name, java.util.function.Function<YamlConfiguration, T> reader, boolean startup,
                                String... contenus) {
        try {
            return merged(name, reader, contenus);
        } catch (InvalidFile e) {
            if (!startup) {
                throw e;
            }
            getLogger().severe(name + " invalide, celui du jar le remplace jusqu'au prochain /shguide reload : " + e.getMessage());
            return reader.apply(resource(name));
        }
    }

    /** Un son absent du config.yml du serveur joue celui du jar : c'est la seule section pour laquelle le jar sert de défaut. */
    private YamlConfiguration sonsDuJar() {
        YamlConfiguration out = new YamlConfiguration();
        ConfigurationSection sons = resource("config.yml").getConfigurationSection("sons");
        if (sons != null) {
            for (String k : sons.getKeys(true)) {
                if (!sons.isConfigurationSection(k)) {
                    out.set("sons." + k, sons.get(k));
                }
            }
        }
        return out;
    }

    private YamlConfiguration resource(String name) {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(getResource(name), StandardCharsets.UTF_8));
    }

    /**
     * Fichier du serveur (copié depuis le jar s'il manque) complété des options nouvelles du jar, hors sections de
     * contenu ; le jar y est en valeurs par défaut jusqu'à ce que « reader » les change.
     */
    private <T> T merged(String name, java.util.function.Function<YamlConfiguration, T> reader, String... contenus) {
        YamlConfiguration file;
        try {
            file = FichierConfig.charger(this, name, contenus);
        } catch (InvalidConfigurationException | IOException e) {
            throw unreadable(name, e);
        }
        try {
            return reader.apply(file);
        } catch (RuntimeException e) {
            throw new InvalidFile(name, e);
        }
    }

    /** nouveautes.yml n'a que du contenu : il n'est pas comparé à celui du jar. */
    private Nouveautes readNews(List<String> errors) {
        try {
            return Nouveautes.read(FichierConfig.lire(new File(getDataFolder(), NEWS).toPath()), errors);
        } catch (InvalidConfigurationException | IOException e) {
            throw unreadable(NEWS, e);
        }
    }

    /** Le fichier est déjà nommé dans nos messages : la cause dit la ligne et le problème sans le répéter. */
    private static InvalidFile unreadable(String name, Exception e) {
        Exception clear = e.getCause() instanceof InvalidConfigurationException inner ? inner : e;
        return new InvalidFile(name, new IllegalArgumentException(clear.getMessage()));
    }

    /** Les zones ont assez de cases pour les tâches d'un jour, les paliers de la série et les étapes du tutoriel. */
    private static List<String> missingSlots(Settings s, MenusConfig menus) {
        List<String> errors = new ArrayList<>();
        Map<String, Integer> needed = Map.of("taches", s.tasks().size() + (s.rotating().isEmpty() ? 0 : 1), "paliers", s.stepDays().size(),
                "etapes", s.accueil().tutorial().steps().size());
        for (MenusConfig.Ecran e : menus.screens().values()) {
            needed.forEach((type, count) -> {
                MenusConfig.Zone z = e.zones().get(type);
                if (z != null && z.slots().size() < count) {
                    errors.add("menus." + e.id() + ".zones." + type + ".cases : " + count + " cases attendues");
                }
            });
        }
        return errors;
    }

    /**
     * Coupe ou remet la flèche (tutoriel et objectif du moment).
     *
     * @return vrai si la flèche est maintenant coupée, faux si elle est remise, null si le joueur n'est pas encore chargé
     */
    Boolean toggleArrow(Player p) {
        Sessions.Session s = sessions.get(p.getUniqueId());
        if (s == null) {
            messages().send(p, "chargement");
            return null;
        }
        s.state.arrowOff = !s.state.arrowOff;
        sessions.markDirty(p);
        if (s.state.arrowOff) {
            fleche.setTarget(p, null, "");
        }
        pointToObjective(p, s);
        messages().send(p, s.state.arrowOff ? "fleche-off" : "fleche-on");
        return s.state.arrowOff;
    }

    /** La flèche mène au lieu de l'objectif du moment, s'il en a un et si le joueur ne l'a pas coupée. */
    void pointToObjective(Player p, Sessions.Session s) {
        fleche.setGoal(p, s.state.arrowOff || s.objective == null ? null : s.objective.place());
    }

    Settings settings() {
        return files.settings();
    }

    MenusConfig menus() {
        return files.menus();
    }

    Nouveautes nouveautes() {
        return files.nouveautes();
    }

    Messages messages() {
        return files.messages();
    }

    Origine origine() {
        return origine;
    }

    Sessions sessions() {
        return sessions;
    }

    Retour retour() {
        return retour;
    }

    Accueil accueil() {
        return accueil;
    }

    Fleche fleche() {
        return fleche;
    }

    Question question() {
        return question;
    }

    NewcomersView newcomers() {
        return newcomers;
    }

    AnnonceBarre annonceBarre() {
        return annonceBarre;
    }

    Absence absence() {
        return absence;
    }

    Arrivee arrivee() {
        return arrivee;
    }

    Annonces annonces() {
        return annonces;
    }

    Moments moments() {
        return moments;
    }

    GuideStore store() {
        return store;
    }

    LocalDate today() {
        return LocalDate.now(settings().zone());
    }

    /** Au prochain tick sur le fil principal ; plus rien ne part quand le plugin s'arrête. */
    void sync(Runnable r) {
        if (isEnabled()) {
            Bukkit.getScheduler().runTask(this, r);
        }
    }

    void syncLater(Runnable r, long ticks) {
        if (isEnabled()) {
            Bukkit.getScheduler().runTaskLater(this, r, ticks);
        }
    }

    /**
     * Tout de suite sur le fil principal, sinon au prochain tick. Avec les mondes en parallèle (DivineMC), commandes et
     * événements d'un joueur peuvent arriver sur le fil de son monde, où Bukkit.isPrimaryThread() répond vrai.
     */
    void onMain(Runnable r) {
        if (Thread.currentThread() == mainThread) {
            r.run();
        } else {
            sync(r);
        }
    }

    /** Commandes de la config : [console] en console, sinon lancées par le joueur ; {joueur} = son pseudo. */
    void runCommands(Player p, List<String> commands) {
        for (String raw : commands) {
            dispatch(p, raw.replace("{joueur}", p.getName()));
        }
    }

    /** Une commande déjà complète : [console] en console, sinon lancée par le joueur ; une ligne vide ne fait rien. */
    void dispatch(Player p, String command) {
        String cmd = command.trim();
        if (cmd.isEmpty()) {
            return;
        }
        try {
            if (cmd.startsWith("[console]")) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.substring("[console]".length()).trim());
            } else {
                playerCommand(p, cmd);
            }
        } catch (RuntimeException e) {
            // une commande en panne n'empêche pas les suivantes (les autres cadeaux)
            getLogger().log(Level.SEVERE, "Commande « " + cmd + " » en échec pour " + p.getName(), e);
        }
    }

    /**
     * Commande du joueur, comme s'il l'avait tapée : performCommand seul n'avertit pas les plugins qui écoutent les commandes
     * (menus DeluxeMenus, restrictions de combat...).
     */
    void playerCommand(Player p, String command) {
        String line = command.startsWith("/") ? command : "/" + command;
        PlayerCommandPreprocessEvent e;
        try {
            e = new PlayerCommandPreprocessEvent(p, line);
        } catch (LinkageError changed) {
            // ce constructeur est réservé au serveur : s'il change un jour, la commande passe par le chat (la console l'écrit en plus)
            p.chat(line);
            return;
        }
        Bukkit.getPluginManager().callEvent(e);
        String typed = e.getMessage().startsWith("/") ? e.getMessage().substring(1) : e.getMessage();
        if (!e.isCancelled() && !typed.isBlank()) {
            p.performCommand(typed);
        }
    }

    void sound(Player p, String key) {
        Settings.Son son = settings().sounds().get(key);
        if (son != null && !son.silent()) {
            p.playSound(p.getLocation(), son.name(), son.volume(), son.pitch());
        }
    }
}
