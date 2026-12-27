package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;

/**
 * /restart <secondes> [message] (console uniquement).
 * Lance le même compte à rebours que /compte, puis kick tout le monde et arrête le serveur.
 * Le redémarrage lui-même dépend de ton hébergeur : il doit relancer le serveur après l'arrêt.
 */
public final class RestartCommand implements CommandExecutor {

    private static final int MAX_SECONDS = 60;
    private static final String DEFAULT_MESSAGE = "Restart du serveur";

    private final JavaPlugin plugin;
    private final CountdownCommand countdown;

    public RestartCommand(JavaPlugin plugin, CountdownCommand countdown) {
        this.plugin = plugin;
        this.countdown = countdown;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof ConsoleCommandSender)) {
            sender.sendMessage("§cCette commande ne s'utilise que depuis la console.");
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage("§cUsage : /restart <secondes> [message]");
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

        String message = args.length > 1
                ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                : DEFAULT_MESSAGE;

        countdown.start(seconds, message, this::restartNow);
        sender.sendMessage("§aRestart programmé dans " + seconds + " secondes.");
        return true;
    }

    private void restartNow() {
        Component reason = Component.text(
                "Le serveur redémarre. Reconnecte-toi dans quelques instants.",
                NamedTextColor.RED);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.kick(reason);
        }
        Bukkit.getScheduler().runTaskLater(plugin, Bukkit::shutdown, 20L);
    }
}
