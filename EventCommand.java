package fr.monserveur.plugin;

import org.bukkit.Bukkit;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class EventCommand implements CommandExecutor, Listener {

    private static final Pattern DURATION = Pattern.compile("^(\\d+)(mois|d|h|m|s)$");
    private static final Map<String, BarColor> COLORS = Map.of(
            "rouge", BarColor.RED,
            "bleu", BarColor.BLUE,
            "vert", BarColor.GREEN,
            "rose", BarColor.PINK,
            "violet", BarColor.PURPLE,
            "blanc", BarColor.WHITE,
            "jaune", BarColor.YELLOW
    );

    private final JavaPlugin plugin;
    private BossBar bar;
    private BukkitTask endTask;

    public EventCommand(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("serverplugin.event")) {
            sender.sendMessage("§cTu n'as pas la permission.");
            return true;
        }
        if (args.length < 3) {
            sender.sendMessage("§cUsage : /event <nom> <couleur> <durée> (ex : 5m, 1h, 1d, 1mois)");
            return true;
        }

        long ticks = parseTicks(args[args.length - 1]);
        if (ticks <= 0) {
            sender.sendMessage("§cDurée invalide. Exemples : 5m, 1h, 1d, 1mois.");
            return true;
        }

        BarColor color = COLORS.getOrDefault(args[args.length - 2].toLowerCase(Locale.ROOT), BarColor.PURPLE);
        String name = String.join(" ", Arrays.copyOfRange(args, 0, args.length - 2));

        stop();
        bar = Bukkit.createBossBar("§6Évènement en cours : §f" + name, color, BarStyle.SOLID);
        Bukkit.getOnlinePlayers().forEach(bar::addPlayer);

        endTask = plugin.getServer().getScheduler().runTaskLater(plugin, this::stop, ticks);
        sender.sendMessage("§aÉvènement lancé : §f" + name);
        return true;
    }

    public void stop() {
        if (bar != null) {
            bar.removeAll();
            bar = null;
        }
        if (endTask != null) {
            endTask.cancel();
            endTask = null;
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (bar != null) bar.addPlayer(p);
    }

    static long parseTicks(String input) {
        Matcher m = DURATION.matcher(input.toLowerCase(Locale.ROOT));
        if (!m.matches()) return -1;
        long n = Long.parseLong(m.group(1));
        long seconds = switch (m.group(2)) {
            case "mois" -> n * 30L * 86400L;
            case "d" -> n * 86400L;
            case "h" -> n * 3600L;
            case "m" -> n * 60L;
            default -> n;
        };
        return seconds * 20L;
    }
}
