package fr.monserveur.plugin;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

/**
 * Enceintes sans PvP créées par le staff.
 * /pvpzone add <nom> <x1> <z1> <x2> <z2>  (ops, dans le monde où tu te trouves)
 * /pvpzone remove <nom> | /pvpzone list
 * Dans une enceinte, aucun joueur ne peut en frapper un autre (épées, arcs, etc.).
 */
public final class PvpZoneManager implements CommandExecutor, Listener {

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;

    public PvpZoneManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "pvpzones.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder pvpzones.yml : " + e.getMessage());
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("serverplugin.pvpzone")) {
            sender.sendMessage("§cTu n'as pas la permission.");
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage("§cUsage : /pvpzone add <nom> <x1> <z1> <x2> <z2> | remove <nom> | list");
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "add" -> {
                if (!(sender instanceof Player p) || args.length != 6) {
                    sender.sendMessage("§cUsage (en jeu) : /pvpzone add <nom> <x1> <z1> <x2> <z2>");
                    return true;
                }
                try {
                    String base = "zones." + args[1];
                    data.set(base + ".world", p.getWorld().getName());
                    data.set(base + ".x1", Integer.parseInt(args[2]));
                    data.set(base + ".z1", Integer.parseInt(args[3]));
                    data.set(base + ".x2", Integer.parseInt(args[4]));
                    data.set(base + ".z2", Integer.parseInt(args[5]));
                    save();
                    sender.sendMessage("§aEnceinte sans PvP « " + args[1] + " » créée.");
                } catch (NumberFormatException ex) {
                    sender.sendMessage("§cLes coordonnées doivent être des nombres entiers.");
                }
            }
            case "remove" -> {
                if (args.length != 2) {
                    sender.sendMessage("§cUsage : /pvpzone remove <nom>");
                    return true;
                }
                data.set("zones." + args[1], null);
                save();
                sender.sendMessage("§aEnceinte « " + args[1] + " » supprimée.");
            }
            case "list" -> {
                ConfigurationSection zones = data.getConfigurationSection("zones");
                if (zones == null || zones.getKeys(false).isEmpty()) {
                    sender.sendMessage("§7Aucune enceinte sans PvP.");
                    return true;
                }
                for (String name : zones.getKeys(false)) {
                    sender.sendMessage("§e" + name + " §7" + zones.getString(name + ".world") + " "
                            + zones.getInt(name + ".x1") + "," + zones.getInt(name + ".z1") + " → "
                            + zones.getInt(name + ".x2") + "," + zones.getInt(name + ".z2"));
                }
            }
            default -> sender.sendMessage("§cUsage : /pvpzone add|remove|list");
        }
        return true;
    }

    private boolean inZone(Location l) {
        ConfigurationSection zones = data.getConfigurationSection("zones");
        if (zones == null) return false;
        for (String name : zones.getKeys(false)) {
            if (!l.getWorld().getName().equals(zones.getString(name + ".world"))) continue;
            int minX = Math.min(zones.getInt(name + ".x1"), zones.getInt(name + ".x2"));
            int maxX = Math.max(zones.getInt(name + ".x1"), zones.getInt(name + ".x2"));
            int minZ = Math.min(zones.getInt(name + ".z1"), zones.getInt(name + ".z2"));
            int maxZ = Math.max(zones.getInt(name + ".z1"), zones.getInt(name + ".z2"));
            if (l.getBlockX() >= minX && l.getBlockX() <= maxX && l.getBlockZ() >= minZ && l.getBlockZ() <= maxZ) return true;
        }
        return false;
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (e.getDamager() instanceof Player p) attacker = p;
        else if (e.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player sp) attacker = sp;
        if (attacker == null) return;
        if (inZone(victim.getLocation()) || inZone(attacker.getLocation())) {
            e.setCancelled(true);
            attacker.sendMessage("§cPvP interdit dans cette enceinte.");
        }
    }
}
