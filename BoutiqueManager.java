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

import java.util.List;

/**
 * /boutique : achat avec des rubis.
 * Premium 1 mois : 150 rubis. Premium+ 1 mois : 300 rubis. Passe premium : 100 rubis.
 * Repère prix réel : 100 rubis = 0,99 € (paiement en argent réel pas encore branché).
 */
public final class BoutiqueManager implements CommandExecutor, Listener {

    private static final long PREMIUM_PRICE = 150;
    private static final long PLUS_PRICE = 300;
    private static final long PASS_PRICE = 100;

    private static final class BoutiqueHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final JavaPlugin plugin;
    private final RubisManager rubis;
    private final PremiumManager premium;

    public BoutiqueManager(JavaPlugin plugin, RubisManager rubis, PremiumManager premium) {
        this.plugin = plugin;
        this.rubis = rubis;
        this.premium = premium;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        Inventory inv = Bukkit.createInventory(new BoutiqueHolder(), 27,
                Component.text("Boutique", NamedTextColor.GOLD, TextDecoration.BOLD));
        inv.setItem(11, item(Material.NETHER_STAR, "Premium (1 mois)", NamedTextColor.GOLD, PREMIUM_PRICE,
                "Armure premium, pseudo doré, étoile dorée"));
        inv.setItem(13, item(Material.END_CRYSTAL, "Premium+ (1 mois)", NamedTextColor.LIGHT_PURPLE, PLUS_PRICE,
                "Pseudo arc-en-ciel, étoile arc-en-ciel, +1 000 000 $, passe niveau 10, une pièce premium+ par mois"));
        inv.setItem(15, item(Material.GOLD_INGOT, "Passe Omega", NamedTextColor.YELLOW, PASS_PRICE,
                "Passe de combat Omega"));
        p.openInventory(inv);
        return true;
    }

    private static ItemStack item(Material material, String name, NamedTextColor color, long price, String desc) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Component.text(name, color, TextDecoration.BOLD));
        meta.lore(List.of(
                Component.text(price + " rubis", NamedTextColor.RED),
                Component.text("100 rubis = 0,99 € en réel", NamedTextColor.GRAY),
                Component.text(desc, NamedTextColor.WHITE)));
        stack.setItemMeta(meta);
        return stack;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof BoutiqueHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;

        long price;
        int slot = e.getSlot();
        if (slot == 11) price = PREMIUM_PRICE;
        else if (slot == 13) price = PLUS_PRICE;
        else if (slot == 15) price = PASS_PRICE;
        else return;

        if (HeadManager.isRoyal(p.getUniqueId())) price = 0;
        if (rubis.get(p.getUniqueId()) < price) {
            p.sendMessage("§cIl te faut " + price + " rubis. Achète-en avec /rubis acheter.");
            return;
        }
        rubis.set(p.getUniqueId(), rubis.get(p.getUniqueId()) - price);
        rubis.refresh(p);
        p.closeInventory();

        if (slot == 15) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "pass premium " + p.getName());
            p.sendMessage("§aPasse premium activée.");
        } else {
            premium.grant(p.getUniqueId(), slot == 13 ? "premium+" : "premium");
            p.sendMessage("§aAbonnement " + (slot == 13 ? "premium+" : "premium") + " activé pour 1 mois.");
        }
    }
}
