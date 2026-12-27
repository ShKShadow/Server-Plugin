package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;

public final class AnnounceCommand implements CommandExecutor {

    private static final Map<String, TextColor> COLORS = Map.of(
            "rouge", NamedTextColor.RED,
            "bleu", NamedTextColor.BLUE,
            "vert", NamedTextColor.GREEN,
            "jaune", NamedTextColor.YELLOW,
            "orange", NamedTextColor.GOLD,
            "violet", NamedTextColor.LIGHT_PURPLE,
            "blanc", NamedTextColor.WHITE,
            "cyan", NamedTextColor.AQUA
    );

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("serverplugin.announce")) {
            sender.sendMessage("§cTu n'as pas la permission.");
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage("§cUsage : /announce <couleur> <message>");
            sender.sendMessage("§7Couleurs : " + String.join(", ", COLORS.keySet()));
            return true;
        }

        TextColor color = COLORS.getOrDefault(args[0].toLowerCase(Locale.ROOT), NamedTextColor.WHITE);
        String message = String.join(" ", Arrays.copyOfRange(args, 1, args.length));

        Component announce = Component.text("ANNONCE📣: ", NamedTextColor.RED, TextDecoration.BOLD)
                .append(Component.text(message, color));

        Bukkit.getOnlinePlayers().forEach(p -> p.sendMessage(announce));
        return true;
    }
}
