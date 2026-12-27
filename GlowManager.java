package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** /glow <couleur|rainbow|off> : contour coloré. Premium : jaune. Premium+ : toutes couleurs et rainbow. */
public final class GlowManager implements CommandExecutor, Listener {

    private final JavaPlugin plugin;
    private final PremiumManager premium;
    private final TabOrderManager tab;
    private final File file;
    private final YamlConfiguration data;
    private final Map<UUID, String> colors = new HashMap<>();
    private final Map<UUID, Integer> rainbowStep = new HashMap<>();

    private static final String[] NAMES = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
            "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"};
    private static final String[] RAINBOW = {"red", "gold", "yellow", "green", "aqua", "blue", "light_purple"};

    public GlowManager(JavaPlugin plugin, PremiumManager premium, TabOrderManager tab) {
        this.plugin = plugin;
        this.premium = premium;
        this.tab = tab;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "glow.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        // Pas de sauvegarde : le glow se désactive à chaque déconnexion.
    }

    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::refresh, 40L, 40L);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::rainbowTick, 10L, 10L);
    }

    private void save() {
        // volontairement vide : le glow n'est pas conservé entre deux connexions
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        colors.remove(e.getPlayer().getUniqueId());
        rainbowStep.remove(e.getPlayer().getUniqueId());
        stopGlow(e.getPlayer());
    }

    /**
     * Couleur de la surbrillance = couleur de l'équipe personnelle du joueur dans le tab
     * (une équipe par joueur : grade et préfixe restent en place, rien n'est déplacé).
     */
    private void applyColor(Player p, String color) {
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        Team t = sb.getEntryTeam(p.getName());
        if (t == null) {
            tab.apply(p);
            t = sb.getEntryTeam(p.getName());
        }
        NamedTextColor c = NamedTextColor.NAMES.value(color);
        if (t != null && c != null) t.color(c);
        p.setGlowing(true);
    }

    /** Arrête le glow : couleur de l'équipe remise à blanc, le préfixe de grade reste en place. */
    private void stopGlow(Player p) {
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        Team t = sb.getEntryTeam(p.getName());
        if (t != null) t.color(NamedTextColor.WHITE);
        p.setGlowing(false);
    }

    private void refresh() {
        for (Map.Entry<UUID, String> en : colors.entrySet()) {
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null || en.getValue().equals("rainbow")) continue;
            applyColor(p, en.getValue());
        }
    }

    private void rainbowTick() {
        for (Map.Entry<UUID, String> en : colors.entrySet()) {
            if (!en.getValue().equals("rainbow")) continue;
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null) continue;
            int step = rainbowStep.merge(en.getKey(), 1, Integer::sum) % RAINBOW.length;
            applyColor(p, RAINBOW[step]);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        // rien : le glow ne revient pas à la reconnexion
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Réservé aux joueurs."); return true; }
        if (args.length != 1) { p.sendMessage("§cUsage : /glow <couleur|rainbow|off>"); return true; }
        String arg = args[0].toLowerCase(Locale.ROOT);
        if (arg.equals("off")) {
            colors.remove(p.getUniqueId());
            stopGlow(p);
            save();
            p.sendMessage("§7Contour désactivé.");
            return true;
        }
        String tier = premium.tierOf(p.getUniqueId());
        if (tier == null) { p.sendMessage("§cRéservé aux premium et premium+."); return true; }
        if (tier.equals("premium") && !arg.equals("yellow")) { p.sendMessage("§cLes premium n'ont que le jaune (/glow yellow)."); return true; }
        if (!arg.equals("rainbow") && !java.util.List.of(NAMES).contains(arg)) { p.sendMessage("§cCouleur inconnue."); return true; }
        if (arg.equals("rainbow") && tier.equals("premium")) { p.sendMessage("§cLe rainbow est réservé aux premium+."); return true; }
        colors.put(p.getUniqueId(), arg);
        save();
        if (!arg.equals("rainbow")) applyColor(p, arg);
        p.sendMessage(Component.text("Contour : " + arg, NamedTextColor.GREEN));
        return true;
    }
}
