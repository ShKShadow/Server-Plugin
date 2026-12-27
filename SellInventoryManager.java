package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.File;
import java.util.Locale;

/**
 * /sell inventory : vend tout le stock (hotbar + sac), sans l'armure ni la main secondaire.
 * Prix lus dans plugins/BasePlugin/sell.yml. Les objets spéciaux (nom personnalisé ou enchantés) ne se vendent pas.
 */
public final class SellInventoryManager implements Listener {

    private final BasePlugin base;
    private final File sellFile;

    public SellInventoryManager(BasePlugin base) {
        this.base = base;
        this.sellFile = new File(base.getDataFolder(), "sell.yml");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String msg = e.getMessage().trim().toLowerCase(Locale.ROOT);
        if (!msg.equals("/sell inventory") && !msg.equals("/sell inv")) return;
        e.setCancelled(true);
        sellAll(e.getPlayer());
    }

    private double priceOf(Material m) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(sellFile);
        ConfigurationSection prix = y.getConfigurationSection("prix");
        double def = y.getDouble("prix-par-defaut", 0.5);
        if (prix == null) return def;
        return prix.getDouble(m.name(), def);
    }

    private void sellAll(Player p) {
        PlayerInventory inv = p.getInventory();
        double total = 0;
        int sold = 0;
        ItemStack[] contents = inv.getStorageContents(); // hotbar + sac, sans armure ni main secondaire
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (it == null || it.getType().isAir()) continue;
            double unit = priceOf(it.getType());
            if (unit <= 0) continue;
            total += unit * it.getAmount();
            sold += it.getAmount();
            contents[i] = null;
        }
        inv.setStorageContents(contents);
        if (sold == 0) {
            p.sendMessage(Component.text("Rien à vendre dans ton inventaire.", NamedTextColor.GRAY));
            return;
        }
        var stats = base.getStatsManager().get(p.getUniqueId());
        stats.setMoney(stats.getMoney() + total);
        base.getStatsManager().save();
        p.sendMessage(Component.text("Vendu " + sold + " objet(s) pour " + String.format(java.util.Locale.FRANCE, "%.2f", total) + " $.", NamedTextColor.GREEN));
    }
}
