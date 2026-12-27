package fr.monserveur.plugin;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.stream.Stream;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /adminhouse : téléporte les ops dans le monde "adminhouse" (monde normal, pas plat, jamais réinitialisé).
 * /adminhouse setspawn : définit le point d'apparition à ta position (à faire dans l'adminhouse).
 * Le monde est créé au premier passage. /adminhouse leave pour revenir au monde principal.
 */
public final class AdminHouseManager implements CommandExecutor, org.bukkit.event.Listener {

    private static final String WORLD_NAME = "adminhouse";

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;
    private BukkitTask checkTask;

    public AdminHouseManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "adminhouse.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    /** Reset quotidien : vérifié chaque minute ; le point d'apparition sauvegardé est réappliqué. */
    public void start() {
        // Pas de reset : le monde adminhouse est permanent.
    }

    public void stop() {
        if (checkTask != null) checkTask.cancel();
    }

    private void saveSpawn(Location l) {
        data.set("spawn.x", l.getX());
        data.set("spawn.y", l.getY());
        data.set("spawn.z", l.getZ());
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder adminhouse.yml : " + e.getMessage());
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        if (!p.hasPermission("serverplugin.adminhouse")) {
            p.sendMessage("§cTu n'as pas la permission.");
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("setspawn")) {
            if (!p.getWorld().getName().equals(WORLD_NAME)) {
                p.sendMessage("§cPlace-toi dans l'adminhouse pour définir son point d'apparition.");
                return true;
            }
            p.getWorld().setSpawnLocation(p.getLocation().getBlockX(), p.getLocation().getBlockY(), p.getLocation().getBlockZ());
            saveSpawn(p.getLocation());
            p.sendMessage("§aPoint d'apparition de l'adminhouse défini à ta position.");
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("leave")) {
            p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
            p.sendMessage("§aTu es revenu dans le monde principal.");
            return true;
        }

        World world = getOrCreate();
        p.teleport(world.getSpawnLocation());
        p.sendMessage("§aBienvenue dans l'adminhouse. §7/adminhouse leave §apour revenir.");
        return true;
    }

    private World getOrCreate() {
        World world = Bukkit.getWorld(WORLD_NAME);
        if (world != null) return world;
        WorldCreator creator = new WorldCreator(WORLD_NAME)
                .environment(World.Environment.NORMAL)
                .type(WorldType.NORMAL);
        World created = Bukkit.createWorld(creator);
        if (created != null && data.contains("spawn.x")) {
            created.setSpawnLocation(data.getInt("spawn.x"), data.getInt("spawn.y"), data.getInt("spawn.z"));
        }
        return created;
    }

    private static boolean inAdminHouse(org.bukkit.entity.Entity en) {
        return en.getWorld().getName().equals(WORLD_NAME);
    }

    @org.bukkit.event.EventHandler
    public void onTeleport(org.bukkit.event.player.PlayerTeleportEvent e) {
        if (e.getPlayer().isOp()) return;
        boolean from = e.getFrom().getWorld() != null && e.getFrom().getWorld().getName().equals(WORLD_NAME);
        boolean to = e.getTo() != null && e.getTo().getWorld() != null && e.getTo().getWorld().getName().equals(WORLD_NAME);
        if (from || to) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(net.kyori.adventure.text.Component.text("Téléportation désactivée dans l'adminhouse.", net.kyori.adventure.text.format.NamedTextColor.RED));
        }
    }

    @org.bukkit.event.EventHandler(ignoreCancelled = true)
    public void onPvp(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (e.getEntity() instanceof org.bukkit.entity.Player && inAdminHouse(e.getEntity())) e.setCancelled(true);
    }

    @org.bukkit.event.EventHandler
    public void onGlide(org.bukkit.event.entity.EntityToggleGlideEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.Player p)) return;
        if (p.isOp() || !inAdminHouse(p) || !e.isGliding()) return;
        e.setCancelled(true);
        p.sendMessage(net.kyori.adventure.text.Component.text("Élytres désactivées dans l'adminhouse.", net.kyori.adventure.text.format.NamedTextColor.RED));
    }
}
