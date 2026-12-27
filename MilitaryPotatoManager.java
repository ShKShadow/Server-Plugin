package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Patate militaire (verte) : taper un joueur avec kick le joueur du serveur.
 * /givepatate <pseudo> (ops).
 */
public final class MilitaryPotatoManager implements CommandExecutor, Listener {

    private final NamespacedKey key;

    public MilitaryPotatoManager(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "patate_militaire");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("serverplugin.givepatate")) {
            sender.sendMessage("§cTu n'as pas la permission.");
            return true;
        }
        if (args.length != 1) {
            sender.sendMessage("§cUsage : /givepatate <pseudo>");
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage("§cJoueur introuvable (il doit être connecté).");
            return true;
        }
        target.getInventory().addItem(createItem());
        sender.sendMessage("§aPatate militaire donnée à " + target.getName() + ".");
        target.sendMessage("§aTu as reçu la §lPATATE MILITAIRE§a.");
        return true;
    }

    public ItemStack createItem() {
        ItemStack item = new ItemStack(Material.POTATO);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Patate militaire", NamedTextColor.GREEN, TextDecoration.BOLD));
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isPotato(ItemStack item) {
        return item != null && item.getType() == Material.POTATO && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player attacker)) return;
        if (!(e.getEntity() instanceof Player victim)) return;
        if (!isPotato(attacker.getInventory().getItemInMainHand())) return;

        e.setCancelled(true);
        victim.kick(Component.text("Tu as été frappé par une patate militaire.", NamedTextColor.GREEN));
        attacker.sendMessage("§aPatate militaire : " + victim.getName() + " a été kické.");
    }
}
