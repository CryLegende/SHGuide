package org.Cry_Legende.sHGuide;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import org.bukkit.configuration.ConfigurationSection;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Les touches du jeu dans un texte : « {touche:key.swapOffhand} » devient, à l'écran, la touche que CE joueur a réglée. Là où le
 * texte ne passe pas par le jeu (scoreboard, placeholders, objets de menu), la touche d'origine de « touches » la remplace.
 */
final class Touches {

    private static final Pattern TOKEN = Pattern.compile("\\{touche:([A-Za-z0-9_.]{1,60})}");

    private static volatile Map<String, String> defaults = Map.of("key.swapOffhand", "F");

    private Touches() {
    }

    /** Section touches de config.yml : « swapOffhand: F » pour key.swapOffhand. */
    static void read(ConfigurationSection c) {
        Map<String, String> read = new HashMap<>();
        if (c != null) {
            c.getKeys(false).forEach(key -> read.put("key." + key, c.getString(key, "")));
        }
        read.putIfAbsent("key.swapOffhand", "F");
        defaults = Map.copyOf(read);
    }

    /** Le composant avec la vraie touche du joueur à la place des jetons. */
    static Component shown(Component text, String raw) {
        return raw.contains("{touche:") ? text.replaceText(TextReplacementConfig.builder().match(TOKEN)
                .replacement((match, builder) -> Component.keybind(match.group(1))).build()) : text;
    }

    /** Le texte seul, avec la touche d'origine. */
    static String plain(String text) {
        return text == null || !text.contains("{touche:") ? text
                : TOKEN.matcher(text).replaceAll(match -> Matcher.quoteReplacement(defaults.getOrDefault(match.group(1), match.group(1))));
    }
}
