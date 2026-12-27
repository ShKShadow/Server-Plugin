package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Récompense de loyauté de Noël 2026 : entre le 25 déc. 00h00 et le 26 déc. 00h00 (Paris),
 * chaque joueur qui se connecte reçoit l'armure de Noël (une seule fois). Feux d'artifice + message.
 */
public final class NoelManager implements Listener {

    private static final LocalDateTime DEBUT = LocalDateTime.of(2026, 12, 25, 0, 0);
    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 26, 0, 0);
    private static final Color[] COULEURS = {Color.RED, Color.LIME, Color.AQUA, Color.YELLOW, Color.FUCHSIA, Color.WHITE};

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;

    public NoelManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "noel-2026.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    private static boolean fenetreOuverte() {
        LocalDateTime now = LocalDateTime.now(ZoneId.of("Europe/Paris"));
        return !now.isBefore(DEBUT) && now.isBefore(FIN);
    }

    /** Les 4 pièces de l'armure de Noël (netherite, sans enchantement). */
    public static List<ItemStack> armure() {
        List<ItemStack> l = new ArrayList<>();
        l.add(piece(Material.NETHERITE_HELMET, "Casque du Bonhomme de Neige"));
        l.add(piece(Material.NETHERITE_CHESTPLATE, "Plastron de Noël"));
        l.add(piece(Material.NETHERITE_LEGGINGS, "Jambières de Noël"));
        l.add(piece(Material.NETHERITE_BOOTS, "Bottes de Noël"));
        return l;
    }

    private static ItemStack piece(Material m, String nom) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(nom, NamedTextColor.WHITE, TextDecoration.BOLD));
        meta.lore(List.of(Component.text("Rareté : Noël 2026", NamedTextColor.RED)));
        if (meta instanceof org.bukkit.inventory.meta.ArmorMeta am) {
            // Ornement « boulon » en quartz (blanc) : garniture d'armure
            org.bukkit.inventory.meta.trim.TrimMaterial mat = org.bukkit.Registry.TRIM_MATERIAL.get(org.bukkit.NamespacedKey.minecraft("quartz"));
            org.bukkit.inventory.meta.trim.TrimPattern pat = org.bukkit.Registry.TRIM_PATTERN.get(org.bukkit.NamespacedKey.minecraft("bolt"));
            if (mat != null && pat != null) am.setTrim(new org.bukkit.inventory.meta.trim.ArmorTrim(mat, pat));
            it.setItemMeta(am);
            return it;
        }
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!fenetreOuverte()) return;
        String key = "reçu." + p.getUniqueId();
        if (data.getBoolean(key, false)) return;
        for (ItemStack it : armure()) p.getInventory().addItem(it);
        data.set(key, true);
        try { data.save(file); } catch (IOException ex) { plugin.getLogger().severe("noel-2026.yml : " + ex.getMessage()); }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (int i = 0; i < 3; i++) {
                final int k = i;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    Firework fw = p.getWorld().spawn(p.getLocation().add(0, 2, 0), Firework.class);
                    FireworkMeta m = fw.getFireworkMeta();
                    m.addEffect(FireworkEffect.builder().withColor(COULEURS).withFade(COULEURS).with(FireworkEffect.Type.BALL_LARGE).build());
                    m.setPower(1 + k);
                    fw.setFireworkMeta(m);
                }, 10L * k);
            }
        }, 40L);
        Bukkit.broadcast(Component.text("Joyeux noël à " + p.getName() + ", il vient de récupérer sa récompense de loyauté au serveur ^u^", NamedTextColor.RED, TextDecoration.BOLD));
    }
}
