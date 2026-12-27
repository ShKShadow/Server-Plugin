package fr.monserveur.plugin;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;

public final class WarpManager {

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration cfg;

    public WarpManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "warps.yml");
        this.cfg = YamlConfiguration.loadConfiguration(file);
    }

    public void set(String name, Location loc) {
        String path = "warps." + name.toLowerCase(Locale.ROOT);
        cfg.set(path + ".world", loc.getWorld().getName());
        cfg.set(path + ".x", loc.getX());
        cfg.set(path + ".y", loc.getY());
        cfg.set(path + ".z", loc.getZ());
        cfg.set(path + ".yaw", (double) loc.getYaw());
        cfg.set(path + ".pitch", (double) loc.getPitch());
        save();
    }

    public boolean delete(String name) {
        String path = "warps." + name.toLowerCase(Locale.ROOT);
        if (!cfg.contains(path)) return false;
        cfg.set(path, null);
        save();
        return true;
    }

    public Location get(String name) {
        ConfigurationSection s = cfg.getConfigurationSection("warps." + name.toLowerCase(Locale.ROOT));
        if (s == null) return null;
        World world = Bukkit.getWorld(s.getString("world", ""));
        if (world == null) return null;
        return new Location(world,
                s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                (float) s.getDouble("yaw"), (float) s.getDouble("pitch"));
    }

    public Set<String> names() {
        ConfigurationSection s = cfg.getConfigurationSection("warps");
        return s == null ? Collections.emptySet() : s.getKeys(false);
    }

    private void save() {
        try {
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder warps.yml : " + e.getMessage());
        }
    }
}
