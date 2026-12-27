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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** /menu : panels par thème. Clic sur un thème = liste des commandes ; clic sur une commande = son usage. */
public final class MenuManager implements CommandExecutor, Listener {

    private static final Map<String, List<String>> THEMES = new LinkedHashMap<>();
    static {
        THEMES.put("Villes", List.of("ville", "villeadminadd", "pvpzone"));
        THEMES.put("Boutique et rubis", List.of("boutique", "rubis", "achetercleexaltee", "recherche", "atm", "ec", "craft"));
        THEMES.put("Premium", List.of("pub", "pubdelete", "modpub", "glow", "premiumtime", "premiumgive", "delpremium", "completepremium"));
        THEMES.put("Personnage RP", List.of("rp", "nom", "metiers", "rule"));
        THEMES.put("Social", List.of("bloque", "tpahere", "tpahereaccept", "couriel", "sugg", "langue", "help", "wiki"));
        THEMES.put("Événements", List.of("event", "eventprogram", "compte", "announce", "compteur", "explodenow", "nukereprendre", "restore", "refairenuke", "restart", "spawnmarchant", "marchantdespawn", "marchantmenu", "marchantcompletepasse"));
        THEMES.put("Serveur et admin", List.of("pw", "bugreport", "bugs", "testworld", "adminhouse", "adminpanel", "journalmaj", "givespecial", "lootboxexaltee", "tetes", "gel", "mute", "ecreset", "tvmod", "tvcheck", "dreamok"));
    }

    private static final class ThemeHolder implements InventoryHolder {
        final String theme; // null = accueil
        ThemeHolder(String theme) { this.theme = theme; }
        @Override public Inventory getInventory() { return null; }
    }

    private final org.bukkit.plugin.java.JavaPlugin plugin;

    public MenuManager(org.bukkit.plugin.java.JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Réservé aux joueurs."); return true; }
        openHome(p);
        return true;
    }

    private void openHome(Player p) {
        Inventory inv = Bukkit.createInventory(new ThemeHolder(null), 27,
                Component.text("Menu du serveur", NamedTextColor.GOLD, TextDecoration.BOLD));
        int slot = 10;
        for (String theme : THEMES.keySet()) {
            inv.setItem(slot++, item(Material.BOOK, theme, THEMES.get(theme).size() + " commandes"));
        }
        p.openInventory(inv);
    }

    private void openTheme(Player p, String theme) {
        List<String> cmds = THEMES.get(theme);
        Inventory inv = Bukkit.createInventory(new ThemeHolder(theme), 54,
                Component.text(theme, NamedTextColor.GOLD, TextDecoration.BOLD));
        int slot = 0;
        for (String c : cmds) {
            if (slot >= 45) break;
            String usage = plugin.getDescription().getCommands().get(c) == null ? "/" + c
                    : String.valueOf(plugin.getDescription().getCommands().get(c).getOrDefault("usage", "/" + c));
            String desc = plugin.getDescription().getCommands().get(c) == null ? "" : String.valueOf(plugin.getDescription().getCommands().get(c).getOrDefault("description", ""));
            inv.setItem(slot++, item(Material.PAPER, "/" + c, usage, desc));
        }
        inv.setItem(49, item(Material.ARROW, "Retour", "Menu principal"));
        p.openInventory(inv);
    }

    private static ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.YELLOW, TextDecoration.BOLD));
        java.util.List<Component> l = new java.util.ArrayList<>();
        for (String x : lore) l.add(Component.text(x, NamedTextColor.GRAY));
        meta.lore(l);
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof ThemeHolder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        ItemStack it = e.getCurrentItem();
        if (it == null || it.getType().isAir()) return;
        String name = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(it.getItemMeta().displayName());
        if (h.theme == null) {
            openTheme(p, name);
        } else if (name.equals("Retour")) {
            openHome(p);
        } else {
            p.closeInventory();
            String usage = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(it.getItemMeta().lore().get(0));
            p.sendMessage(Component.text("Usage : " + usage, NamedTextColor.GREEN));
        }
    }
}
