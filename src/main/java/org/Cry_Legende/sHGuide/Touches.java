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

    /** « touche {touche:…} » : sur Bedrock, le mot « touche » part avec elle. */
    private static final Pattern NAMED = Pattern.compile("(?iu)(?:la )?touche ((?:&[0-9a-fk-or])*)(?=\\{touche:)");

    private static volatile Map<String, String> defaults = Map.of("key.swapOffhand", "F");
    private static volatile Map<String, String> bedrock = Map.of("key.swapOffhand", "/menu");
    private static volatile String bedrockPrefix = ".";

    private Touches() {
    }

    /** Sections touches et touches-bedrock de config.yml : « swapOffhand: F » pour key.swapOffhand. */
    static void read(ConfigurationSection java, ConfigurationSection withoutKeyboard) {
        defaults = names(java, "F");
        bedrock = names(withoutKeyboard, "/menu");
        bedrockPrefix = withoutKeyboard == null ? "." : withoutKeyboard.getString("prefixe", ".");
    }

    private static Map<String, String> names(ConfigurationSection c, String menu) {
        Map<String, String> read = new HashMap<>();
        if (c != null) {
            c.getKeys(false).stream().filter(key -> !key.equals("prefixe")).forEach(key -> read.put("key." + key, c.getString(key, "")));
        }
        read.putIfAbsent("key.swapOffhand", menu);
        return Map.copyOf(read);
    }

    /** Joueur Bedrock (Geyser) : son pseudo commence par « prefixe », et il n'a pas de clavier. */
    static boolean isBedrock(String name) {
        return !bedrockPrefix.isEmpty() && name.startsWith(bedrockPrefix);
    }

    /** « Appuyez sur la touche F » devient « Appuyez sur /menu » : les touches écrites en toutes lettres, sans le mot « touche ». */
    static String bedrock(String text) {
        return text == null || !text.contains("{touche:") ? text : fill(NAMED.matcher(text).replaceAll("$1"), bedrock);
    }

    /** Le composant avec la vraie touche du joueur à la place des jetons. */
    static Component shown(Component text, String raw) {
        return raw.contains("{touche:") ? text.replaceText(TextReplacementConfig.builder().match(TOKEN)
                .replacement((match, builder) -> Component.keybind(match.group(1))).build()) : text;
    }

    /** Le texte seul, avec la touche d'origine. */
    static String plain(String text) {
        return text == null || !text.contains("{touche:") ? text
                : fill(text, defaults);
    }

    private static String fill(String text, Map<String, String> names) {
        return TOKEN.matcher(text).replaceAll(match -> Matcher.quoteReplacement(names.getOrDefault(match.group(1), match.group(1))));
    }
}
