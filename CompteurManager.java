package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** /compteur : nombre de joueurs uniques et prochain objectif. Objectif atteint : feux d'artifices rainbow pour tous. */
public final class CompteurManager implements CommandExecutor, Listener {

    private static final int[] GOALS = {100, 250, 500, 1000, 2500, 5000};
    private static final Color[] RAINBOW = {Color.RED, Color.ORANGE, Color.YELLOW, Color.LIME, Color.AQUA, Color.BLUE, Color.PURPLE};

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;

    public CompteurManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "compteur.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    /** Nombre de joueurs uniques : lu depuis bienvenue.yml (WelcomeManager). */
    public int count() {
        File w = new File(plugin.getDataFolder(), "bienvenue.yml");
        return YamlConfiguration.loadConfiguration(w).getStringList("done").size();
    }

    private int nextGoal(int n) {
        for (int g : GOALS) if (n < g) return g;
        return -1;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.getServer().getScheduler().runTaskLater(plugin, this::checkGoals, 60L);
    }

    private void checkGoals() {
        int n = count();
        List<Integer> reached = new ArrayList<>(data.getIntegerList("reached"));
        boolean changed = false;
        for (int g : GOALS) {
            if (n >= g && !reached.contains(g)) {
                reached.add(g);
                changed = true;
                Bukkit.broadcast(Component.text("Objectif atteint : " + g + " joueurs ! Merci à tous.", NamedTextColor.GOLD));
                for (Player p : Bukkit.getOnlinePlayers()) fireworks(p);
            }
        }
        if (changed) {
            data.set("reached", reached);
            try { data.save(file); } catch (IOException ex) { plugin.getLogger().severe("compteur.yml : " + ex.getMessage()); }
        }
    }

    private void fireworks(Player p) {
        for (int i = 0; i < 3; i++) {
            final int k = i;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                Firework fw = p.getWorld().spawn(p.getLocation().add(0, 1, 0), Firework.class);
                FireworkMeta meta = fw.getFireworkMeta();
                meta.addEffect(FireworkEffect.builder().withColor(RAINBOW).withFade(RAINBOW)
                        .with(FireworkEffect.Type.BALL_LARGE).build());
                meta.setPower(1 + k);
                fw.setFireworkMeta(meta);
            }, 10L * i);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        int n = count();
        int next = nextGoal(n);
        sender.sendMessage(Component.text("Joueurs uniques : " + n, NamedTextColor.GOLD));
        sender.sendMessage(Component.text(next < 0 ? "Tous les objectifs sont atteints !" : "Prochain objectif : " + next + " joueurs", NamedTextColor.YELLOW));
        return true;
    }
}
