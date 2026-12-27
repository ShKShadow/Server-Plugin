package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * /sugg <texte> : envoie une suggestion en jeu (tout le monde).
 * /sugg list : affiche les 10 dernières suggestions (ops).
 */
public final class SuggestionCommand implements CommandExecutor {

    private static final String SEP = "\t";
    private static final int SHOWN = 10;
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;

    public SuggestionCommand(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "suggestions.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        if (args.length == 0) {
            p.sendMessage("§cUsage : /sugg <ta suggestion>");
            return true;
        }
        if (args[0].equalsIgnoreCase("list")) {
            if (!p.hasPermission("serverplugin.sugg.list")) {
                p.sendMessage("§cTu n'as pas la permission.");
                return true;
            }
            show(p);
            return true;
        }

        String text = String.join(" ", Arrays.copyOfRange(args, 0, args.length));
        String stamp = LocalDateTime.now(ZoneId.systemDefault()).format(FORMAT);
        List<String> entries = new ArrayList<>(data.getStringList("suggestions"));
        entries.add(stamp + SEP + p.getName() + SEP + text);
        data.set("suggestions", entries);
        save();

        p.sendMessage(Component.text("Merci ! Ta suggestion a été envoyée.", NamedTextColor.GREEN));
        Component notice = Component.text("[Suggestion] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                .append(Component.text(p.getName() + " : " + text, NamedTextColor.YELLOW));
        Bukkit.getOnlinePlayers().stream()
                .filter(o -> o.hasPermission("serverplugin.sugg.list"))
                .forEach(o -> o.sendMessage(notice));
        return true;
    }

    private void show(Player p) {
        List<String> entries = data.getStringList("suggestions");
        if (entries.isEmpty()) {
            p.sendMessage("§7Aucune suggestion pour le moment.");
            return;
        }
        p.sendMessage("§6§lDernières suggestions");
        int start = Math.max(0, entries.size() - SHOWN);
        for (int i = entries.size() - 1; i >= start; i--) {
            String[] parts = entries.get(i).split(SEP, 3);
            if (parts.length < 3) continue;
            p.sendMessage("§e" + parts[0] + " §6" + parts[1] + " §f" + parts[2]);
        }
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder suggestions.yml : " + e.getMessage());
        }
    }
}
