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
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** /adminpanel : toutes les commandes réservées aux admins (permissions par défaut : op). */
public final class AdminPanelManager implements CommandExecutor, Listener {

    private final JavaPlugin plugin;

    private static final class PanelHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public AdminPanelManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        if (!p.isOp()) {
            p.sendMessage("§cTu n'as pas la permission.");
            return true;
        }
        Map<String, Map<String, Object>> cmds = plugin.getDescription().getCommands();
        List<String> opPerms = new ArrayList<>();
        if (plugin.getDescription().getPermissions() != null) {
            for (org.bukkit.permissions.Permission perm : plugin.getDescription().getPermissions()) {
                if (perm.getDefault() == org.bukkit.permissions.PermissionDefault.OP) opPerms.add(perm.getName());
            }
        }
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> en : cmds.entrySet()) {
            Object perm = en.getValue() == null ? null : en.getValue().get("permission");
            if (perm != null && opPerms.contains(String.valueOf(perm))) names.add(en.getKey());
        }
        names.sort(String::compareTo);
        Inventory inv = Bukkit.createInventory(new PanelHolder(), 54,
                Component.text("Panel admin (" + names.size() + ")", NamedTextColor.RED, TextDecoration.BOLD));
        for (int i = 0; i < names.size() && i < 54; i++) {
            String name = names.get(i);
            Map<String, Object> d = cmds.get(name);
            ItemStack item = new ItemStack(Material.COMMAND_BLOCK);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text("/" + name, NamedTextColor.YELLOW, TextDecoration.BOLD));
            meta.lore(List.of(Component.text("Usage : " + d.getOrDefault("usage", "/" + name), NamedTextColor.GRAY),
                    Component.text(String.valueOf(d.getOrDefault("description", "")), NamedTextColor.WHITE)));
            item.setItemMeta(meta);
            inv.setItem(i, item);
        }
        p.openInventory(inv);
        return true;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof PanelHolder) e.setCancelled(true);
    }
}
