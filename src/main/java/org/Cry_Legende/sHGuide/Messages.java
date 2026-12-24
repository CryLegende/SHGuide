package org.Cry_Legende.sHGuide;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Textes de messages.yml. Le fichier du jar sert de valeurs par défaut : une clé absente du fichier du serveur
 * (ajoutée dans une version plus récente) garde le texte du jar, une valeur vide posée exprès reste muette.
 */
public final class Messages {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('&').hexCharacter('#').hexColors().build();
    /** Une commande écrite entre crochets dans un texte : [/hdv]. */
    static final Pattern COMMAND = Pattern.compile("\\[(/[^\\[\\]]+)]");

    private final YamlConfiguration file;

    Messages(YamlConfiguration file) {
        this.file = file;
    }

    /** Envoie chat.« key » ; un message vide n'est pas envoyé. clics.« key » : commande lancée quand on clique dessus. */
    public void send(CommandSender to, String key, String... replacements) {
        String text = replace(file.getString("chat." + key), replacements);
        if (text.isEmpty()) {
            return;
        }
        Component line = chat(to, text);
        String command = text("clics." + key);
        if (!command.isBlank() && to instanceof Player) {
            line = line.style(line.style().merge(click("/" + command)));
        }
        to.sendMessage(line);
    }

    /** Le clic qui lance cette commande, et clics.survol au passage de la souris. */
    private Style click(String command) {
        Style style = Style.style(ClickEvent.runCommand(command));
        String hover = text("clics.survol");
        return hover.isBlank() ? style : style.hoverEvent(HoverEvent.showText(LEGACY.deserialize(hover)));
    }

    /** Ligne de chat où chacune de ces commandes, écrite [/commande], se clique. Codes & ou §. */
    Component clickable(String text, List<String> commands) {
        Component line = LEGACY.deserialize(text.replace('§', '&'));
        for (String command : commands) {
            line = line.replaceText(TextReplacementConfig.builder().matchLiteral("[" + command + "]")
                    .replacement(found -> found.style(style -> style.merge(click(command)))).build());
        }
        return line;
    }

    /** Ligne de messages.yml (chemin complet) qui lance /command au clic ; vide = rien n'est envoyé. */
    public void sendClickable(Player to, String key, String command, String... replacements) {
        String text = replace(file.getString(key), replacements);
        if (!text.isEmpty()) {
            to.sendMessage(chat(to, text).clickEvent(ClickEvent.runCommand("/" + command)));
        }
    }

    public String text(String key, String... replacements) {
        return replace(file.getString(key), replacements);
    }

    public List<String> lines(String key, String... replacements) {
        List<String> lines = new ArrayList<>();
        for (String line : file.getStringList(key)) {
            lines.add(replace(line, replacements));
        }
        return lines;
    }

    public static Component chat(String text) {
        return Touches.shown(LEGACY.deserialize(text), text);
    }

    /** Le même texte pour ce joueur : sur Bedrock, sans clavier, « touche F » devient ce que « touches-bedrock » en dit. */
    public static Component chat(org.bukkit.command.CommandSender to, String text) {
        return Touches.isBedrock(to.getName()) ? LEGACY.deserialize(Touches.bedrock(text)) : chat(text);
    }

    /** Texte d'objet de menu : couleurs lues, sans l'italique que le jeu ajoute. */
    public static Component item(String text) {
        return LEGACY.deserialize(Touches.plain(text)).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static String replace(String text, String... replacements) {
        if (text == null) {
            return "";
        }
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            text = text.replace("{" + replacements[i] + "}", replacements[i + 1]);
        }
        return text;
    }
}
