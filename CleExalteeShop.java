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

import java.util.List;

/** /achetercleexaltee : panel avec la clé des Exaltés au centre, 70 rubis. */
public final class CleExalteeShop implements CommandExecutor, Listener {

    private static final long PRICE = 70;

    private final RubisManager rubis;
    private final ExaltedManager exalted;

    private static final class KeyHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public CleExalteeShop(RubisManager rubis, ExaltedManager exalted) {
        this.rubis = rubis;
        this.exalted = exalted;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        Inventory inv = Bukkit.createInventory(new KeyHolder(), 27,
                Component.text("Clé des Exaltés", NamedTextColor.GOLD, TextDecoration.BOLD));
        ItemStack key = exalted.create(ExaltedManager.KEY_ID);
        ItemMeta meta = key.getItemMeta();
        List<Component> lore = new java.util.ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
        lore.add(Component.text(PRICE + " rubis", NamedTextColor.RED));
        lore.add(Component.text("Clic pour acheter", NamedTextColor.GREEN));
        meta.lore(lore);
        key.setItemMeta(meta);
        inv.setItem(13, key);
        p.openInventory(inv);
        return true;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof KeyHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory() || e.getSlot() != 13) return;
        long have = rubis.get(p.getUniqueId());
        if (have < PRICE) {
            p.sendMessage(Component.text("Il te faut " + PRICE + " rubis.", NamedTextColor.RED));
            return;
        }
        rubis.set(p.getUniqueId(), have - PRICE);
        rubis.refresh(p);
        p.getInventory().addItem(exalted.create(ExaltedManager.KEY_ID));
        p.closeInventory();
        p.sendMessage(Component.text("Clé des Exaltés achetée pour " + PRICE + " rubis.", NamedTextColor.GREEN));
    }
}
