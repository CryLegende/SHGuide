package org.Cry_Legende.sHGuide;

import org.Cry_Legende.socle.Icones;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/** /shguide newcomers : un menu pour un membre du staff, des lignes de texte pour la console (messages.yml, « nouveaux »). */
final class NewcomersView implements Listener {

    static final int DAYS = 7;
    private static final int MAX_DAYS = 60;
    private static final int SIZE = 45;
    private static final int SUMMARY = 4;
    private static final int FINISHED = 40;

    private static final class Holder implements InventoryHolder {
        private Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final SHGuide plugin;

    NewcomersView(SHGuide plugin) {
        this.plugin = plugin;
    }

    static boolean isOurs(Inventory inv) {
        return inv != null && inv.getHolder(false) instanceof Holder;
    }

    /** Lit la table hors du fil principal, remplace les joueurs connectés par leur état du moment, puis montre le résultat. */
    void show(CommandSender to, int days) {
        int period = Math.max(1, Math.min(MAX_DAYS, days));
        LocalDate today = plugin.today();
        String since = Newcomers.since(today, period).toString();
        Map<UUID, Newcomers.Entry> online = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Sessions.Session s = plugin.sessions().get(p.getUniqueId());
            if (s != null && s.state.firstDay != null && s.state.firstDay.compareTo(since) >= 0) {
                // une copie : l'état d'un joueur connecté continue de changer pendant le calcul
                online.put(p.getUniqueId(), new Newcomers.Entry(GuideStore.fromJson(GuideStore.toJson(s.state)), true));
            }
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Newcomers.Report report;
            try {
                Map<UUID, Newcomers.Entry> all = new HashMap<>();
                plugin.store().newcomers(LocalDate.parse(since)).forEach((id, s) -> all.put(id, new Newcomers.Entry(s, false)));
                all.putAll(online);
                report = Newcomers.of(all.values(), plugin.settings().accueil(), today, period);
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "Lecture des nouveaux joueurs impossible", e);
                plugin.sync(() -> plugin.messages().send(to, "nouveaux-erreur"));
                return;
            }
            plugin.sync(() -> {
                if (report.rows().isEmpty() || report.total() + report.before() == 0) {
                    plugin.messages().send(to, "nouveaux-aucun", "jours", Integer.toString(period));
                } else if (to instanceof Player p) {
                    if (p.isOnline()) {
                        menu(p, report);
                    }
                } else {
                    text(to, report);
                }
            });
        });
    }

    private Texte.Contexte summary(Newcomers.Report r) {
        Map<String, String> t = new HashMap<>();
        t.put("jours", Integer.toString(r.days()));
        t.put("total", Integer.toString(r.total()));
        t.put("finis", Integer.toString(r.finished()));
        t.put("finis_pct", Integer.toString(Newcomers.percent(r.finished(), r.total())));
        t.put("en_cours", Integer.toString(r.playing()));
        t.put("revenus", Integer.toString(r.returned()));
        t.put("revenables", Integer.toString(r.returnable()));
        t.put("revenus_pct", Integer.toString(Newcomers.percent(r.returned(), r.returnable())));
        t.put("avant", Integer.toString(r.before()));
        t.put("claviers", Integer.toString(r.keyboards()));
        t.put("geste", Integer.toString(r.moved()));
        t.put("geste_pct", Integer.toString(Newcomers.percent(r.moved(), r.keyboards())));
        t.put("geste_temps", Accueil.clock(r.moveSeconds()));
        return new Texte.Contexte(t, Map.of(), Map.of(), text -> text, plugin.menus().bar());
    }

    private Texte.Contexte step(Newcomers.Report r, Newcomers.Row row) {
        Map<String, String> t = new HashMap<>();
        t.put("numero", Integer.toString(row.number()));
        t.put("texte", Texte.strip(Touches.plain(row.step().text())));
        t.put("faite", Integer.toString(row.done()));
        t.put("faite_pct", Integer.toString(Newcomers.percent(row.done(), r.total())));
        t.put("arretes", Integer.toString(row.stopped()));
        t.put("arretes_pct", Integer.toString(Newcomers.percent(row.stopped(), r.total())));
        t.put("courts", Integer.toString(row.brief()));
        t.put("revenus", Integer.toString(row.back()));
        t.put("pire", Jetons.yes(row.number() == r.worst()));
        Messages m = plugin.messages();
        List<String> names = row.names().stream().map(n -> m.text("nouveaux.pseudo", "joueur", String.valueOf(n))).toList();
        return new Texte.Contexte(t, Map.of(), Map.of("pseudos", names), text -> text, plugin.menus().bar());
    }

    private void menu(Player p, Newcomers.Report r) {
        Messages m = plugin.messages();
        Holder holder = new Holder();
        holder.inv = Bukkit.createInventory(holder, SIZE, Messages.item(m.text("nouveaux.titre")));
        MenusConfig.Style style = plugin.menus().style();
        for (int i = 0; i < SIZE; i++) {
            int row = i / 9;
            int col = i % 9;
            boolean ring = row == 0 || row == 4 || col == 0 || col == 8;
            if (ring || col == 1 || col == 7) {
                pane(holder.inv, i, ring ? style.ring() : style.accent());
            }
        }
        Texte.Contexte all = summary(r);
        put(holder.inv, SUMMARY, "WRITABLE_BOOK", "nouveaux.resume", all, r.total(), false);
        put(holder.inv, FINISHED, "CAKE", "nouveaux.fini", all, r.finished(), false);
        List<Integer> slots = slots(r.rows().size());
        for (int i = 0; i < slots.size(); i++) {
            Newcomers.Row row = r.rows().get(i);
            boolean worst = row.number() == r.worst();
            put(holder.inv, slots.get(i), row.step().icon(), worst ? "nouveaux.pire" : "nouveaux.etape", step(r, row), row.stopped(), worst);
        }
        p.openInventory(holder.inv);
    }

    /** Jusqu'à 15 étapes, cinq par ligne, chaque ligne centrée. */
    static List<Integer> slots(int steps) {
        List<Integer> out = new ArrayList<>();
        int left = Math.min(15, steps);
        for (int row = 1; left > 0; row++) {
            int n = Math.min(5, left);
            left -= n;
            for (int col : switch (n) {
                case 1 -> new int[]{4};
                case 2 -> new int[]{3, 5};
                case 3 -> new int[]{3, 4, 5};
                case 4 -> new int[]{2, 3, 5, 6};
                default -> new int[]{2, 3, 4, 5, 6};
            }) {
                out.add(row * 9 + col);
            }
        }
        return out;
    }

    private static void pane(Inventory inv, int slot, String icon) {
        if (icon.isBlank()) {
            return;
        }
        ItemStack it = Icones.objet(icon, Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Messages.item(" "));
        meta.setHideTooltip(true);
        it.setItemMeta(meta);
        inv.setItem(slot, it);
    }

    /** « key » : nom et lore dans messages.yml ; la pile montre « amount », 1 au moins. */
    private void put(Inventory inv, int slot, String icon, String key, Texte.Contexte c, int amount, boolean glint) {
        Messages m = plugin.messages();
        ItemStack it = Icones.objet(icon, Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Messages.item(Texte.line(m.text(key + ".nom"), c)));
        meta.lore(Texte.lines(m.lines(key + ".lore"), c).stream().map(Messages::item).toList());
        meta.addItemFlags(ItemFlag.values());
        if (glint) {
            meta.setEnchantmentGlintOverride(true);
        }
        int n = Math.max(1, Math.min(99, amount));
        if (n > it.getMaxStackSize()) {
            meta.setMaxStackSize(n);
        }
        it.setItemMeta(meta);
        it.setAmount(n);
        inv.setItem(slot, it);
    }

    private void text(CommandSender to, Newcomers.Report r) {
        Messages m = plugin.messages();
        for (String line : Texte.lines(m.lines("nouveaux.console.resume"), summary(r))) {
            to.sendMessage(Messages.chat(line));
        }
        for (Newcomers.Row row : r.rows()) {
            for (String line : Texte.lines(m.lines("nouveaux.console.etape"), step(r, row))) {
                to.sendMessage(Messages.chat(line));
            }
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (isOurs(e.getInventory())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (isOurs(e.getInventory())) {
            e.setCancelled(true);
        }
    }
}
