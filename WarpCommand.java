package fr.monserveur.plugin;

import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Locale;

public final class WarpCommand implements CommandExecutor {

    private final WarpManager warps;

    public WarpCommand(WarpManager warps) {
        this.warps = warps;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            sendList(p);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "set" -> {
                if (!p.hasPermission("serverplugin.warp.set")) {
                    p.sendMessage("§cTu n'as pas la permission.");
                    return true;
                }
                if (args.length < 2) {
                    p.sendMessage("§cUsage : /pw set <nom>");
                    return true;
                }
                warps.set(args[1], p.getLocation());
                p.sendMessage("§aWarp §e" + args[1] + " §acréé à ta position.");
            }
            case "del" -> {
                if (!p.hasPermission("serverplugin.warp.set")) {
                    p.sendMessage("§cTu n'as pas la permission.");
                    return true;
                }
                if (args.length < 2) {
                    p.sendMessage("§cUsage : /pw del <nom>");
                    return true;
                }
                p.sendMessage(warps.delete(args[1])
                        ? "§aWarp §e" + args[1] + " §asupprimé."
                        : "§cWarp introuvable.");
            }
            default -> teleport(p, args[0]);
        }
        return true;
    }

    private void teleport(Player p, String name) {
        Location loc = warps.get(name);
        if (loc == null) {
            p.sendMessage("§cWarp introuvable.");
            return;
        }
        p.teleport(loc);
        p.sendMessage("§aTéléporté au warp §e" + name + "§a.");
    }

    private void sendList(Player p) {
        if (warps.names().isEmpty()) {
            p.sendMessage("§7Aucun warp pour le moment.");
            return;
        }
        p.sendMessage("§eWarps disponibles : §f" + String.join(", ", warps.names()));
        p.sendMessage("§7Usage : /pw <nom>");
    }
}
