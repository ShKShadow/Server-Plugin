package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Message de bienvenue diffusé à la toute première connexion d'un joueur. */
public final class WelcomeManager implements Listener {

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;

    public WelcomeManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "bienvenue.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        String id = e.getPlayer().getUniqueId().toString();
        List<String> done = new ArrayList<>(data.getStringList("done"));
        if (done.contains(id)) return;
        done.add(id);
        data.set("done", done);
        try {
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Impossible de sauvegarder bienvenue.yml : " + ex.getMessage());
        }
        Bukkit.broadcast(Component.text("Bienvenue " + e.getPlayer().getName() + " sur FL SMP ! Tape /help pour commencer.",
                NamedTextColor.GOLD, TextDecoration.BOLD));
    }
}
