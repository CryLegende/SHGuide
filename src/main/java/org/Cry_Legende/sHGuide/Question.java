package org.Cry_Legende.sHGuide;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.Cry_Legende.socle.DialogBlindness;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Poser une question à Jake (section « question » de config.yml) : le joueur l'écrit dans une fenêtre, et la commande de la
 * config la porte au plugin qui répond. Le guide ne sait ni qui répond, ni quoi.
 */
final class Question implements Listener {

    /**
     * « command » : lancée par le joueur, {question} = ce qu'il a écrit ; vide, Jake ne prend pas de questions.
     * « conditions » : toutes vraies pour en prendre. « dialogIf » : la fenêtre s'ouvre, sinon la question s'écrit dans le chat.
     */
    record Config(String command, List<String> conditions, int max, String dialogIf, int chatSeconds, boolean blind) {

        static Config read(ConfigurationSection c) {
            if (c == null) {
                return new Config("", List.of(), 200, "", 60, true);
            }
            List<String> si = c.getStringList("si");
            for (String cond : si) {
                if (!Condition.valid(cond)) {
                    throw new IllegalArgumentException("question.si : condition illisible « " + cond + " »");
                }
            }
            String command = c.getString("commande", "").trim();
            String name = command.startsWith("[console]") ? command.substring("[console]".length()).trim() : command;
            // le texte du joueur est un argument : il ne choisit jamais la commande
            if (!command.isEmpty() && !name.matches("[^\\s{\\[]+\\s.*\\{question}.*")) {
                throw new IllegalArgumentException("question.commande : le nom d'une commande, puis {question}, sont attendus");
            }
            return new Config(command, List.copyOf(si), Math.max(20, Math.min(1000, c.getInt("longueur-max", 200))),
                    c.getString("dialogue-si", ""), Math.max(10, c.getInt("chat-secondes", 60)),
                    c.getBoolean("aveugler-pendant-dialogue", true));
        }

        /** La commande à lancer pour cette question ; vide s'il ne reste rien à demander. */
        String commandFor(String player, String text) {
            String q = clean(text, max);
            return q.isEmpty() ? "" : command.replace("{joueur}", player).replace("{question}", q);
        }
    }

    private static final String FIELD = "question";
    private static final int WIDTH = 300;
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final SHGuide plugin;
    private final DialogBlindness blindness;
    /** Joueurs qui écrivent leur question dans le chat (client sans fenêtres), et la fin du délai. */
    private final Map<UUID, Long> writing = new ConcurrentHashMap<>();

    Question(SHGuide plugin) {
        this.plugin = plugin;
        this.blindness = new DialogBlindness(plugin, plugin.settings().question().blind());
    }

    /** config.yml vient d'être relu. */
    void reloaded() {
        blindness.setEnabled(plugin.settings().question().blind());
    }

    void close() {
        blindness.shutdown();
        writing.clear();
    }

    /** Une ligne : sans caractère de contrôle ni code couleur, espaces réduits, coupée à « max » caractères. */
    static String clean(String text, int max) {
        if (text == null) {
            return "";
        }
        String t = text.replaceAll("[\\p{Cntrl}§]", " ").replaceAll("\\s+", " ").strip();
        return t.length() <= max ? t : t.substring(0, max).strip();
    }

    /** Vrai si ce joueur peut poser une question maintenant. */
    boolean possible(Player p) {
        Config c = plugin.settings().question();
        if (c.command().isEmpty()) {
            return false;
        }
        Resolver r = Placeholders.of(p);
        for (String cond : c.conditions()) {
            if (!Condition.test(cond, r)) {
                return false;
            }
        }
        return true;
    }

    /** Ouvre la fenêtre ; « screen » : l'écran de Jake où « Annuler » ramène, null s'il n'y en avait pas. */
    void ask(Player p, String screen) {
        if (!possible(p)) {
            plugin.messages().send(p, "question-fermee");
            plugin.sound(p, "refus");
            return;
        }
        Config c = plugin.settings().question();
        boolean window = !c.dialogIf().isEmpty() && Condition.test(c.dialogIf(), Placeholders.of(p));
        if (window && open(p, c, screen)) {
            return;
        }
        p.closeInventory();
        writing.put(p.getUniqueId(), System.currentTimeMillis() + c.chatSeconds() * 1000L);
        plugin.messages().send(p, "question-chat", "annuler", plugin.messages().text("question.mot-annuler"));
    }

    private boolean open(Player p, Config c, String screen) {
        try {
            Messages m = plugin.messages();
            UUID id = p.getUniqueId();
            List<DialogBody> body = new ArrayList<>();
            for (String key : List.of("question.titre", "question.texte")) {
                for (String line : m.lines(key, "joueur", p.getName())) {
                    body.add(DialogBody.plainMessage(Messages.item(line), WIDTH));
                }
            }
            DialogInput field = DialogInput.text(FIELD, Messages.item(m.text("question.champ")))
                    .width(WIDTH).maxLength(c.max()).initial("").build();
            ClickCallback.Options once = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(10)).build();
            ActionButton send = ActionButton.builder(Messages.item(m.text("question.envoyer"))).width(140)
                    .action(DialogAction.customClick((answer, audience) -> online(id, q -> submit(q, answer.getText(FIELD), screen)), once))
                    .build();
            // Échap fait la même chose que ce bouton
            ActionButton cancel = ActionButton.builder(Messages.item(m.text("question.annuler"))).width(140)
                    .action(DialogAction.customClick((answer, audience) -> online(id, q -> back(q, screen)), once))
                    .build();
            DialogBase base = DialogBase.builder(Component.empty())
                    .canCloseWithEscape(true)
                    .afterAction(DialogBase.DialogAfterAction.CLOSE)
                    .body(body)
                    .inputs(List.of(field))
                    .build();
            Dialog dialog = Dialog.create(f -> f.empty().base(base).type(DialogType.confirmation(send, cancel)));
            p.closeInventory();
            blindness.show(p, dialog);
            return true;
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().log(Level.WARNING, "Fenêtre de question impossible pour " + p.getName() + ", il l'écrit dans le chat.", e);
            return false;
        }
    }

    /** Une question vide vaut « Annuler ». */
    private void submit(Player p, String text, String screen) {
        String command = plugin.settings().question().commandFor(p.getName(), text);
        if (command.isEmpty()) {
            back(p, screen);
            return;
        }
        if (!possible(p)) {
            plugin.messages().send(p, "question-fermee");
            plugin.sound(p, "refus");
            return;
        }
        plugin.sound(p, "clic");
        plugin.dispatch(p, command);
    }

    private void back(Player p, String screen) {
        if (screen != null) {
            plugin.sound(p, "navigation");
            GuideMenu.open(plugin, p, screen, 0);
        }
    }

    private void online(UUID id, Consumer<Player> action) {
        if (plugin.isEnabled()) {
            plugin.sync(() -> {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    action.accept(p);
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Long until = writing.remove(e.getPlayer().getUniqueId());
        if (until == null || System.currentTimeMillis() > until) {
            return;
        }
        e.setCancelled(true);
        String text = PLAIN.serialize(e.message()).trim();
        online(e.getPlayer().getUniqueId(), p -> {
            if (text.equalsIgnoreCase(plugin.messages().text("question.mot-annuler"))) {
                plugin.messages().send(p, "question-annulee");
            } else {
                submit(p, text, null);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        writing.remove(e.getPlayer().getUniqueId());
    }
}
