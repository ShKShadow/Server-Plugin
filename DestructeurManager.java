package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Chunk;
import org.bukkit.FireworkEffect;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Destructeur (bâton) : clic droit sur un bloc. Pendant 10 secondes, des feux d'artifice verts
 * partent du ciel au-dessus du chunk, puis le chunk entier est réduit en cendres.
 */
public final class DestructeurManager implements Listener {

    private static final int DELAY_TICKS = 200;
    private static final int BATCH = 4000;
    private static final String ID = "destructeur";

    private final JavaPlugin plugin;
    private final NamespacedKey key;

    public DestructeurManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "destructeur");
    }

    public ItemStack create() {
        ItemStack item = new ItemStack(Material.STICK);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Destructeur", NamedTextColor.DARK_GREEN, TextDecoration.BOLD));
        meta.lore(List.of(Component.text("Clic droit sur un bloc : le chunk est réduit en cendres dans 10 s", NamedTextColor.GRAY)));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, ID);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isDestructeur(ItemStack item) {
        return item != null && item.hasItemMeta()
                && ID.equals(item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }

    @EventHandler(ignoreCancelled = true)
    public void onRightClick(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (!isDestructeur(e.getPlayer().getInventory().getItemInMainHand())) return;
        e.setCancelled(true);
        if (e.getClickedBlock() == null) return;
        start(e.getPlayer(), e.getClickedBlock().getChunk());
    }

    public void start(Player p, Chunk chunk) {
        World world = chunk.getWorld();
        p.sendMessage(Component.text("Destruction du chunk dans 10 secondes...", NamedTextColor.DARK_GREEN, TextDecoration.BOLD));

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (ticks >= DELAY_TICKS) {
                    cancel();
                    burn(world, chunk);
                    return;
                }
                if (ticks % 10 == 0) {
                    ThreadLocalRandom rnd = ThreadLocalRandom.current();
                    double x = chunk.getX() * 16 + rnd.nextDouble(0, 16);
                    double z = chunk.getZ() * 16 + rnd.nextDouble(0, 16);
                    double y = Math.min(world.getMaxHeight() - 10, 120 + rnd.nextInt(30));
                    world.spawn(new org.bukkit.Location(world, x, y, z), Firework.class, fw -> {
                        FireworkMeta meta = fw.getFireworkMeta();
                        meta.addEffect(FireworkEffect.builder().withColor(Color.GREEN).withFade(Color.LIME)
                                .with(FireworkEffect.Type.BALL_LARGE).build());
                        meta.setPower(1);
                        fw.setFireworkMeta(meta);
                    });
                }
                ticks += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    /** Réduit le chunk en cendres, par paquets pour ne pas figer le serveur. */
    private void burn(World world, Chunk chunk) {
        int minY = world.getMinHeight();
        int height = world.getMaxHeight() - minY;
        int total = 16 * 16 * height;
        new BukkitRunnable() {
            int index = 0;

            @Override
            public void run() {
                int end = Math.min(total, index + BATCH);
                for (; index < end; index++) {
                    int x = index % 16;
                    int z = (index / 16) % 16;
                    int y = minY + index / 256;
                    var block = chunk.getBlock(x, y, z);
                    if (block.getType().isAir() || block.getType() == Material.BEDROCK) continue;
                    block.setType(Material.AIR, false);
                }
                if (index >= total) {
                    cancel();
                    world.spawnParticle(org.bukkit.Particle.LARGE_SMOKE,
                            chunk.getX() * 16 + 8.0, minY + 80.0, chunk.getZ() * 16 + 8.0, 300, 8, 20, 8, 0.05);
                    for (Entity en : world.getEntities()) {
                        if (en instanceof Player) continue;
                        if (en.getLocation().getChunk().equals(chunk)) en.remove();
                    }
                    Bukkit.broadcast(Component.text("Un chunk a été réduit en cendres.", NamedTextColor.DARK_GREEN));
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}
