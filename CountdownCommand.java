package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Arrays;

public final class CountdownCommand implements CommandExecutor {

    private static final int MAX_SECONDS = 60;

    private final JavaPlugin plugin;
    private BukkitTask task;

    public CountdownCommand(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("serverplugin.announce")) {
            sender.sendMessage("§cTu n'as pas la permission.");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage("§cUsage : /compte <secondes> <message>");
            return true;
        }

        int seconds;
        try {
            seconds = Integer.parseInt(args[0]);
        } catch (NumberFormatException e) {
            sender.sendMessage("§cLe nombre de secondes doit être un entier.");
            return true;
        }
        if (seconds < 1 || seconds > MAX_SECONDS) {
            sender.sendMessage("§cLe compte à rebours doit durer entre 1 et " + MAX_SECONDS + " secondes.");
            return true;
        }

        String message = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        start(seconds, message, null);
        return true;
    }

    /**
     * Lance un compte à rebours : "⚠ Annonce : message dans N" chaque seconde.
     * onEnd (facultatif) est exécuté une seconde après le dernier message.
     */
    public void start(int seconds, String message, Runnable onEnd) {
        stop();
        final int[] remaining = {seconds};
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (remaining[0] <= 0) {
                stop();
                if (onEnd != null) onEnd.run();
                return;
            }
            Component line = Component.text(
                    "⚠ Annonce : " + message + " dans " + remaining[0],
                    NamedTextColor.RED);
            Bukkit.getOnlinePlayers().forEach(p -> p.sendMessage(line));
            remaining[0]--;
        }, 0L, 20L);
    }

    /** Arrête un compte à rebours en cours. */
    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}
