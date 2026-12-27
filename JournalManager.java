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
import java.util.Locale;

/**
 * Journal des mises à jour.
 * /journalmaj                          : affiche les 10 dernières entrées
 * /journalmaj add <version> <texte>    : ajoute une entrée (devs / ops), date et heure automatiques
 * Données dans journal.yml.
 */
public final class JournalManager implements CommandExecutor {

    private static final int SHOWN = 10;
    private static final String SEP = "\t";
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;

    public JournalManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "journal.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("add")) {
            if (!sender.hasPermission("serverplugin.journal.add")) {
                sender.sendMessage("§cTu n'as pas la permission d'ajouter une entrée.");
                return true;
            }
            if (args.length < 3) {
                sender.sendMessage("§cUsage : /journalmaj add <version> <texte>");
                return true;
            }
            add(sender, args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            return true;
        }
        show(sender);
        return true;
    }

    private void add(CommandSender sender, String version, String text) {
        String stamp = LocalDateTime.now(ZoneId.systemDefault()).format(FORMAT);
        List<String> entries = new ArrayList<>(data.getStringList("entries"));
        entries.add(stamp + SEP + version + SEP + text);
        data.set("entries", entries);
        save();

        sender.sendMessage("§aEntrée ajoutée au journal.");
        Component line = Component.text("[Journal] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                .append(Component.text("Nouvelle entrée : " + version + " — tape /journalmaj pour la lire.", NamedTextColor.YELLOW));
        Bukkit.getOnlinePlayers().forEach(p -> p.sendMessage(line));
    }

    private void show(CommandSender sender) {
        List<String> entries = data.getStringList("entries");
        if (entries.isEmpty()) {
            sender.sendMessage("§7Le journal est vide pour le moment.");
            return;
        }
        sender.sendMessage("§6§lJournal des mises à jour");
        int start = Math.max(0, entries.size() - SHOWN);
        for (int i = entries.size() - 1; i >= start; i--) {
            String[] parts = entries.get(i).split(SEP, 3);
            if (parts.length < 3) continue;
            sender.sendMessage("§e" + parts[0] + " §6" + parts[1] + " §f" + parts[2]);
        }
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder journal.yml : " + e.getMessage());
        }
    }
}
