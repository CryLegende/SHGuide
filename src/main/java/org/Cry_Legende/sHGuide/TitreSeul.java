package org.Cry_Legende.sHGuide;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleSubtitle;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleText;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetTitleTimes;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Titre gardé à l'écran : les titres des autres plugins n'atteignent pas le joueur pendant sa durée. Le nôtre part en
 * paquets silencieux, que cet écouteur ne voit pas. Il garde aussi le chat calme pour un nouveau joueur : aucun message du
 * serveur pendant son arrivée (« quiet »), puis, pendant son tutoriel, pas ceux que la config écarte (rappels, annonces). Il
 * n'est branché sur packetevents que tant qu'un joueur en a besoin.
 */
final class TitreSeul extends PacketListenerAbstract {

    /** Joueur → fin de la garde, en millisecondes. */
    private final Map<UUID, Long> kept = new ConcurrentHashMap<>();
    /**
     * Garde la table et l'écouteur d'accord : une déconnexion arrive sur le fil du monde du joueur, deux à la fois sur deux
     * mondes, et le dernier à partir débranche l'écouteur.
     */
    private final Object lock = new Object();
    private PacketListenerCommon registered;
    /** Joueur → fin du silence du chat, en millisecondes. */
    private final Map<UUID, Long> silent = new ConcurrentHashMap<>();
    /** Joueurs en plein tutoriel : les messages que « hidden » reconnaît leur sont épargnés. */
    private final java.util.Set<UUID> learning = ConcurrentHashMap.newKeySet();
    private volatile java.util.List<java.util.regex.Pattern> hidden = java.util.List.of();

    TitreSeul() {
        super(PacketListenerPriority.LOWEST);
    }

    /** Montre le titre et le garde seul à l'écran pendant « keepTicks ». */
    void show(Player p, Component title, Component subtitle, int in, int stay, int out, int keepTicks) {
        synchronized (lock) {
            kept.put(p.getUniqueId(), System.currentTimeMillis() + keepTicks * 50L);
            listen();
        }
        var players = PacketEvents.getAPI().getPlayerManager();
        players.sendPacketSilently(p, new WrapperPlayServerSetTitleTimes(in, stay, out));
        players.sendPacketSilently(p, new WrapperPlayServerSetTitleSubtitle(subtitle));
        players.sendPacketSilently(p, new WrapperPlayServerSetTitleText(title));
    }

    private void listen() {
        if (registered == null) {
            registered = PacketEvents.getAPI().getEventManager().registerListener(this);
        }
    }

    /** Aucun message du serveur dans le chat de ce joueur, ni au-dessus de sa barre d'objets, pendant ce temps, ou jusqu'à release. */
    void quiet(UUID id, long millis) {
        synchronized (lock) {
            silent.put(id, System.currentTimeMillis() + millis);
            listen();
        }
    }

    /** Au-dessus de la barre d'objets, sans repasser par cette garde : la descente y écrit pendant le silence. */
    void bar(Player p, Component text) {
        PacketEvents.getAPI().getPlayerManager().getUser(p).sendPacketSilently(
                new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerActionBar(text));
    }

    /** Les messages écartés pendant le tutoriel (accueil.tutoriel.messages-caches). */
    void hide(java.util.List<java.util.regex.Pattern> patterns) {
        hidden = patterns;
    }

    /** Le joueur est dans le tutoriel, ou en sort. */
    void learning(UUID id, boolean now) {
        if (now == learning.contains(id)) {
            return;
        }
        synchronized (lock) {
            if (now) {
                learning.add(id);
                listen();
            } else {
                learning.remove(id);
                closeIfUnused();
            }
        }
    }

    /** Fin de la garde du titre et du silence (durée passée, joueur posé sur son île, déconnexion). */
    void release(UUID id) {
        synchronized (lock) {
            kept.remove(id);
            silent.remove(id);
            closeIfUnused();
        }
    }

    private void closeIfUnused() {
        if (kept.isEmpty() && silent.isEmpty() && learning.isEmpty()) {
            close();
        }
    }

    void close() {
        synchronized (lock) {
            kept.clear();
            silent.clear();
            learning.clear();
            if (registered != null) {
                PacketEvents.getAPI().getEventManager().unregisterListener(registered);
                registered = null;
            }
        }
    }

    @Override
    public void onPacketSend(PacketSendEvent e) {
        PacketTypeCommon type = e.getPacketType();
        if (type == PacketType.Play.Server.SYSTEM_CHAT_MESSAGE || type == PacketType.Play.Server.ACTION_BAR) {
            chat(e, type == PacketType.Play.Server.ACTION_BAR);
            return;
        }
        if (type != PacketType.Play.Server.SET_TITLE_TEXT && type != PacketType.Play.Server.SET_TITLE_SUBTITLE
                && type != PacketType.Play.Server.SET_TITLE_TIMES && type != PacketType.Play.Server.CLEAR_TITLES) {
            return;
        }
        UUID id = e.getUser() == null ? null : e.getUser().getUUID();
        Long until = id == null ? null : kept.get(id);
        if (until != null && System.currentTimeMillis() < until) {
            e.setCancelled(true);
        }
    }

    private void chat(PacketSendEvent e, boolean actionBar) {
        UUID id = e.getUser() == null ? null : e.getUser().getUUID();
        if (id == null) {
            return;
        }
        Long until = silent.get(id);
        if (until != null && System.currentTimeMillis() < until) {
            e.setCancelled(true);
            return;
        }
        if (hidden.isEmpty() || !learning.contains(id)) {
            return;
        }
        Component message = actionBar
                ? new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerActionBar(e).getActionBarText()
                : new com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSystemChatMessage(e).getMessage();
        String text = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(message);
        for (java.util.regex.Pattern pattern : hidden) {
            if (pattern.matcher(text).lookingAt()) {
                e.setCancelled(true);
                return;
            }
        }
    }
}
