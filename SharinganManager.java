package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** Mangekyo Sharingan : citrouille sur la tête. Clic droit sur une cible : elle est envoyée dans le monde sharingan. */
public final class SharinganManager implements Listener {

    private static final String WORLD = "sharingan";
    private final JavaPlugin plugin;
    private final NamespacedKey key;

    public SharinganManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "mangekyo_sharingan");
    }

    public ItemStack create() {
        ItemStack item = new ItemStack(Material.CARVED_PUMPKIN);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Mangekyo Sharingan", NamedTextColor.DARK_RED, TextDecoration.BOLD));
        meta.lore(List.of(Component.text("À mettre sur la tête. Clic droit sur une cible.", NamedTextColor.GRAY)));
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private World world() {
        World w = Bukkit.getWorld(WORLD);
        if (w != null) return w;
        w = Bukkit.createWorld(new WorldCreator(WORLD).type(WorldType.FLAT));
        if (w != null) {
            for (int i = 0; i < 10; i++) {
                w.spawnEntity(w.getSpawnLocation().clone().add(i * 3, 1, 5), i % 2 == 0 ? EntityType.ZOMBIE : EntityType.SKELETON);
            }
        }
        return w;
    }

    @EventHandler
    public void onUse(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        ItemStack helmet = p.getInventory().getHelmet();
        if (helmet == null || !helmet.hasItemMeta()
                || !helmet.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE)) return;
        Entity target = e.getRightClicked();
        if (target instanceof Player other && other.equals(p)) return;
        e.setCancelled(true);
        World w = world();
        if (w == null) return;
        target.teleport(w.getSpawnLocation().clone().add(0, 2, 0));
        p.sendMessage(Component.text("Tu as envoyé " + target.getName() + " dans le monde sharingan.", NamedTextColor.DARK_RED));
    }
}
