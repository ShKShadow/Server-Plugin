package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * /wiki : panel listant les commandes du serveur (plugin ServerPlugin et BasePlugin),
 * avec leur usage et leur description. Lit les descriptions dans les plugin.yml,
 * et ne montre que les commandes dont la permission est accessible au joueur.
 */
public final class WikiManager implements CommandExecutor, Listener {

    private static final int PER_PAGE = 45;
    private static final int PREV_SLOT = 45;
    private static final int NEXT_SLOT = 53;
    private static final int WRAP = 40;

    private record Entry(String name, String usage, String description, String source) {
    }

    private static final class WikiHolder implements InventoryHolder {
        final int page;

        WikiHolder(int page) {
            this.page = page;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final JavaPlugin plugin;
    private final com.example.baseplugin.BasePlugin base;

    public WikiManager(JavaPlugin plugin, com.example.baseplugin.BasePlugin base) {
        this.plugin = plugin;
        this.base = base;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        open(p, 0);
        return true;
    }

    private List<Entry> entries(Player p) {
        List<Entry> list = new ArrayList<>();
        collect(p, plugin, "ServerPlugin", list);
        Plugin base = Bukkit.getPluginManager().getPlugin("BasePlugin");
        if (base != null) collect(p, base, "BasePlugin", list);
        list.sort(Comparator.comparing((Entry en) -> category(en.name())).thenComparing(Entry::name));
        return list;
    }

    private void collect(Player p, Plugin owner, String source, List<Entry> out) {
        Map<String, Map<String, Object>> cmds = owner.getDescription().getCommands();
        if (cmds == null) return;
        for (Map.Entry<String, Map<String, Object>> en : cmds.entrySet()) {
            Map<String, Object> d = en.getValue() == null ? Collections.emptyMap() : en.getValue();
            Object perm = d.get("permission");
            if (perm != null && !p.hasPermission(String.valueOf(perm))) continue;
            if (!p.isOp()) {
                com.example.baseplugin.grade.Grade g = base.getGradeManager().gradeOf(p);
                if (g == null || !g.allowsCommand(en.getKey())) continue;
            }
            String usage = String.valueOf(d.getOrDefault("usage", "/" + en.getKey()));
            String desc = String.valueOf(d.getOrDefault("description", "Aucune description."));
            out.add(new Entry(en.getKey(), usage, desc, source));
        }
    }

    private void open(Player p, int requestedPage) {
        List<Entry> all = entries(p);
        int pages = Math.max(1, (all.size() + PER_PAGE - 1) / PER_PAGE);
        int page = Math.max(0, Math.min(requestedPage, pages - 1));

        Inventory inv = Bukkit.createInventory(new WikiHolder(page), 54,
                Component.text("Wiki des commandes (" + (page + 1) + "/" + pages + ")",
                        NamedTextColor.DARK_AQUA, TextDecoration.BOLD));
        for (int i = 0; i < PER_PAGE; i++) {
            int idx = page * PER_PAGE + i;
            if (idx >= all.size()) break;
            inv.setItem(i, item(all.get(idx)));
        }
        if (page > 0) inv.setItem(PREV_SLOT, arrow("« Page précédente"));
        if (page < pages - 1) inv.setItem(NEXT_SLOT, arrow("Page suivante »"));
        p.openInventory(inv);
    }

    /** Catégorie d'une commande, pour trier le wiki. */
    static String category(String name) {
        return switch (name) {
            case "ville", "tpahere", "tpahereaccept", "bloque", "mute", "gel", "eventprogram" -> "1 - Villes & social";
            case "rubis", "boutique", "atm", "recherche", "pw", "premiumgive", "delpremium", "completepremium",
                 "ec", "craft", "ecreset" -> "2 - Économie & boutique";
            case "rp", "nom", "langue", "couriel", "sugg", "wiki", "rule", "journalmaj", "tvmod", "tvcheck", "dreamok" -> "3 - Personnage & serveur";
            case "givenuke", "nukereprendre", "restore", "refairenuke", "explodenow", "event", "compte", "announce",
                 "catalyseur", "givespecial", "givepatate", "spawnmarchant", "marchantdespawn", "marchantcompletepasse", "testworld", "adminhouse", "restart" -> "4 - Événements & objets";
            default -> "5 - Autres";
        };
    }

    private static ItemStack item(Entry e) {
        ItemStack stack = new ItemStack(e.source().equals("BasePlugin") ? Material.BOOK : Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text("/" + e.name(), NamedTextColor.YELLOW, TextDecoration.BOLD));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("Catégorie : " + category(e.name()).substring(4), NamedTextColor.DARK_AQUA));
        lore.add(Component.text("Usage : " + e.usage(), NamedTextColor.GRAY));
        for (String line : wrap(e.description(), WRAP)) {
            lore.add(Component.text(line, NamedTextColor.WHITE));
        }
        lore.add(Component.text("Plugin : " + e.source(), NamedTextColor.DARK_GRAY));
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    private static ItemStack arrow(String label) {
        ItemStack stack = new ItemStack(Material.ARROW);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(label, NamedTextColor.GREEN, TextDecoration.BOLD));
        stack.setItemMeta(meta);
        return stack;
    }

    private static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split("\\s+")) {
            if (current.length() > 0 && current.length() + 1 + word.length() > width) {
                lines.add(current.toString());
                current.setLength(0);
            }
            if (current.length() > 0) current.append(' ');
            current.append(word);
        }
        if (current.length() > 0) lines.add(current.toString());
        return lines;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof WikiHolder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        if (e.getSlot() == PREV_SLOT && holder.page > 0) {
            open(p, holder.page - 1);
        } else if (e.getSlot() == NEXT_SLOT) {
            open(p, holder.page + 1);
        }
    }
}
