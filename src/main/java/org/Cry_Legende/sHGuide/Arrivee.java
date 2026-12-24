package org.Cry_Legende.sHGuide;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.List;

/**
 * Arrivée d'un nouveau joueur sur son île : à sa première entrée dans le monde des îles le jour de son arrivée, il
 * repart « hauteur » blocs plus haut, le regard vers son île, et redescend doucement sous un grand titre. Les commandes
 * de « commandes » suivent (dialogue d'accueil, sons…), chacune après ses ticks.
 */
final class Arrivee implements Listener {

    private final SHGuide plugin;
    /** Null sans packetevents : le titre de l'arrivée n'est alors pas protégé. */
    private final TitreSeul alone;
    /** Joueurs en train de descendre vers leur île : le tutoriel attend qu'ils soient posés. */
    private final java.util.Set<java.util.UUID> landing = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Joueurs à qui « heure » est montrée. */
    private final java.util.Set<java.util.UUID> daylit = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Heure de la dernière téléportation de chacun. Une île quittée pour une autre passe par le spawn : deux coup sur coup. */
    private final java.util.Map<java.util.UUID, Long> moved = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long SETTLED_MILLIS = 3000;
    /** Chute lente en filet : descendu de son siège, puis revenu sur le serveur en l'air (son jeu met quelques secondes à charger). */
    private static final int SOFT_FALL_TICKS = 100;
    private static final int RETURN_FALL_TICKS = 300;

    Arrivee(SHGuide plugin) {
        this.plugin = plugin;
        this.alone = Bukkit.getPluginManager().isPluginEnabled("packetevents") ? new TitreSeul() : null;
    }

    void close() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            daylight(p, false, -1);
            if (landing(p)) {
                // plus personne ne fait descendre son siège
                p.leaveVehicle();
                leaveInMidAir(p);
            }
        }
        if (alone != null) {
            alone.close();
        }
    }

    /**
     * Toute première connexion : le chat reste vide jusqu'à ce que le joueur soit posé sur son île (« chat-calme »), au lieu de
     * lui montrer dix lignes et autant de commandes pendant qu'il regarde ailleurs.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onFirstJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        AccueilConfig c = plugin.settings().accueil();
        if (alone != null && c.enabled() && c.arrival() != null && c.arrival().quietSeconds() > 0 && !e.getPlayer().hasPlayedBefore()) {
            alone.quiet(e.getPlayer().getUniqueId(), c.arrival().quietSeconds() * 1000L);
        }
    }

    /** Le joueur est en plein tutoriel : les rappels et les annonces de « messages-caches » lui sont épargnés. */
    void learning(Player p, boolean now) {
        AccueilConfig c = plugin.settings().accueil();
        // seulement dans le monde des îles : le spawn garde l'heure que lui donne une fête
        daylight(p, now && c.arrival() != null && p.getWorld().getName().equals(c.arrival().world()), c.tutorial().time());
        if (alone != null) {
            alone.hide(plugin.settings().accueil().tutorial().hidden());
            alone.learning(p.getUniqueId(), now);
        }
    }

    /**
     * Les bulles « Nouvelle(s) recette(s) » du jeu cachent la barre de l'étape à chaque nouvel objet : pas pendant le tutoriel. Les
     * recettes sont apprises quand même, le livre vert les montre.
     */
    @EventHandler
    public void onRecipe(org.bukkit.event.player.PlayerRecipeDiscoverEvent e) {
        Sessions.Session s = plugin.sessions().get(e.getPlayer().getUniqueId());
        AccueilConfig c = plugin.settings().accueil();
        if (c.enabled() && (s == null ? !e.getPlayer().hasPlayedBefore() : plugin.accueil().learning(e.getPlayer().getUniqueId(), s.state, c))) {
            e.shouldShowNotification(false);
        }
    }

    /** « heure » : un débutant voit son île en plein jour, même la nuit. Un joueur qui a réglé son heure la garde. */
    private void daylight(Player p, boolean now, long time) {
        if (now && time >= 0) {
            if (p.isPlayerTimeRelative() && p.getPlayerTimeOffset() == 0) {
                p.setPlayerTime(time, false);
                daylit.add(p.getUniqueId());
            }
        } else if (daylit.remove(p.getUniqueId())) {
            p.resetPlayerTime();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(org.bukkit.event.player.PlayerTeleportEvent e) {
        moved.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    /** Millisecondes avant de pouvoir dire où est ce joueur : 0, ou ce qu'il reste des trois secondes après une téléportation. */
    long settling(java.util.UUID id) {
        Long at = moved.get(id);
        return at == null ? 0 : Math.max(0, at + SETTLED_MILLIS - System.currentTimeMillis());
    }

    /** Vrai entre l'arrivée du nouveau joueur et le moment où il pose le pied sur son île. */
    boolean landing(Player p) {
        return landing.contains(p.getUniqueId());
    }

    private void landed(Player p, AccueilConfig.Arrival a) {
        if (!landing.remove(p.getUniqueId()) || !p.isOnline()) {
            return;
        }
        if (alone != null) {
            alone.release(p.getUniqueId());
        }
        if (a.endPitch() <= 90) {
            // le joueur relève la tête vers ce qui est devant lui, au lieu de garder le nez au sol de la descente
            Location eyes = p.getEyeLocation();
            eyes.setPitch(a.endPitch());
            org.bukkit.util.Vector ahead = eyes.toVector().add(eyes.getDirection().multiply(6));
            p.lookAt(ahead.getX(), ahead.getY(), ahead.getZ(), io.papermc.paper.entity.LookAnchor.EYES);
        }
        plugin.accueil().landed(p);
    }

    /**
     * Le joueur part, ou le serveur s'arrête, pendant la descente : son siège n'est pas enregistré avec lui, il reviendrait en l'air
     * et tomberait de toute la hauteur. La chute lente est enregistrée avec lui et l'attend à son retour.
     */
    private void leaveInMidAir(Player p) {
        if (landing.remove(p.getUniqueId())) {
            softFall(p, RETURN_FALL_TICKS);
        }
    }

    private static void softFall(Player p, int ticks) {
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, ticks, 0, false, false, false));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        leaveInMidAir(e.getPlayer());
        daylit.remove(e.getPlayer().getUniqueId());
        moved.remove(e.getPlayer().getUniqueId());
        if (alone != null) {
            alone.release(e.getPlayer().getUniqueId());
            alone.learning(e.getPlayer().getUniqueId(), false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        AccueilConfig c = plugin.settings().accueil();
        AccueilConfig.Arrival a = c.arrival();
        Player p = e.getPlayer();
        if (!c.enabled() || a == null || !p.getWorld().getName().equals(a.world())) {
            return;
        }
        // l'état du joueur n'est touché que par le fil principal (l'événement peut venir du fil d'un monde)
        plugin.onMain(() -> arrived(p, a));
    }

    private void arrived(Player p, AccueilConfig.Arrival a) {
        Sessions.Session s = plugin.sessions().get(p.getUniqueId());
        if (s == null || s.state.firstDay == null || s.state.arrived) {
            return;
        }
        s.state.arrived = true;
        s.dirty = true;
        if (!plugin.today().toString().equals(s.state.firstDay)) {
            return;
        }
        landing.add(p.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> play(p, a), 10L);
    }

    /** Lance l'arrivée (aussi par /shguide accueil <joueur> arrivee pour la tester). */
    void play(Player p, AccueilConfig.Arrival a) {
        if (!p.isOnline() || !p.getWorld().getName().equals(a.world())) {
            landed(p, a);
            return;
        }
        landing.add(p.getUniqueId());
        if (a.height() <= 0 || a.speed() <= 0) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> landed(p, a), Math.max(1, a.keepTicks()));
        }
        if (a.height() > 0) {
            Location home = p.getLocation().clone();
            Location up = home.clone().add(0, a.height(), 0);
            up.setPitch(a.pitch());
            p.teleport(up);
            p.setFallDistance(0);
            if (a.speed() > 0) {
                descend(p, home, up, a);
            } else if (a.fallSeconds() > 0) {
                softFall(p, a.fallSeconds() * 20);
            }
        }
        if (!a.title().isEmpty() || !a.subtitle().isEmpty()) {
            showTitle(p, a);
        }
        if (!a.sound().isEmpty()) {
            p.playSound(p.getLocation(), a.sound(), 1f, 1f);
        }
        for (AccueilConfig.Timed t : a.commands()) {
            Runnable run = () -> {
                if (p.isOnline()) {
                    plugin.runCommands(p, List.of(t.command()));
                }
            };
            if (t.tick() == 0) {
                run.run();
            } else {
                Bukkit.getScheduler().runTaskLater(plugin, run, t.tick());
            }
        }
    }

    /**
     * Descente « sur rail » : le joueur est assis sur un item display vide (invisible) qui descend de « vitesse-descente »
     * blocs par seconde jusqu'au point de départ ; le client interpole chaque déplacement, la caméra glisse sans à-coups.
     * Un appui sur Maj le fait descendre de lui-même (chute lente en filet).
     */
    private void descend(Player p, Location home, Location up, AccueilConfig.Arrival a) {
        ItemDisplay seat = up.getWorld().spawn(up, ItemDisplay.class, e -> {
            e.setPersistent(false);
            e.setTeleportDuration(3);
        });
        if (!seat.addPassenger(p)) {
            plugin.getLogger().warning("Arrivée de " + p.getName() + " : montée refusée, chute lente à la place.");
        }
        // le jeu écrit « Appuyez sur Maj pour descendre » dès qu'il voit le joueur assis : notre texte passe juste après, et y reste
        for (long tick : new long[]{1, 3, 6}) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> bar(p, a), tick);
        }
        double step = a.speed() / 10.0;
        long max = Math.max(40L, (long) Math.ceil(a.height() / a.speed() * 20) + 40);
        long[] elapsed = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            elapsed[0] += 2;
            if (elapsed[0] % 20 == 2) {
                bar(p, a);
            }
            boolean riding = p.isOnline() && seat.isValid() && seat.getPassengers().contains(p);
            Location at = seat.getLocation();
            if (!riding || at.getY() <= home.getY() + 0.05 || elapsed[0] >= max) {
                task.cancel();
                if (seat.isValid()) {
                    seat.eject();
                    seat.remove();
                }
                if (p.isOnline()) {
                    p.setFallDistance(0);
                    if (!a.bar().isEmpty()) {
                        // posé : ce que disait la descente s'efface avec elle
                        write(p, Component.empty());
                    }
                    if (!riding) {
                        softFall(p, SOFT_FALL_TICKS);
                    }
                }
                landed(p, a);
                return;
            }
            Location next = at.clone();
            next.setY(Math.max(home.getY(), at.getY() - step));
            seat.teleport(next);
        }, 10L, 2L);
    }

    /** « barre » : ce qui s'écrit au-dessus de la barre d'objets pendant la descente. */
    private void bar(Player p, AccueilConfig.Arrival a) {
        if (!a.bar().isEmpty() && p.isOnline() && landing(p)) {
            write(p, Messages.chat(p, Messages.replace(a.bar(), "joueur", p.getName())));
        }
    }

    /** « attente » : ce qui s'écrit au-dessus de la barre d'objets tant que l'île se prépare. */
    void waiting(Player p, AccueilConfig.Arrival a) {
        if (!a.waitBar().isEmpty()) {
            write(p, Messages.chat(p, Messages.replace(a.waitBar(), "joueur", p.getName())));
        }
    }

    private void write(Player p, Component text) {
        if (alone != null) {
            alone.bar(p, text);
        } else {
            p.sendActionBar(text);
        }
    }

    /** Titre de l'arrivée, seul à l'écran jusqu'à la fin de la descente si « titre-seul ». */
    private void showTitle(Player p, AccueilConfig.Arrival a) {
        Component title = Messages.chat(p, Messages.replace(a.title(), "joueur", p.getName()));
        Component subtitle = Messages.chat(p, Messages.replace(a.subtitle(), "joueur", p.getName()));
        if (alone == null || !a.alone()) {
            p.showTitle(Title.title(title, subtitle,
                    Title.Times.times(ticks(a.fadeIn()), ticks(a.stay()), ticks(a.fadeOut()))));
            return;
        }
        alone.show(p, title, subtitle, a.fadeIn(), a.stay(), a.fadeOut(), a.keepTicks());
        // sans descente, le titre protégé est rendu ici ; avec elle, landed() l'a déjà fait
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (landing(p)) {
                alone.release(p.getUniqueId());
            }
        }, a.keepTicks());
    }

    private static Duration ticks(int t) {
        return Duration.ofMillis(Math.max(0, t) * 50L);
    }
}
