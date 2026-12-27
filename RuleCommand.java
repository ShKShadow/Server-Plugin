package fr.monserveur.plugin;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** /rule : affiche les règles du serveur (liste rules dans config.yml). */
public final class RuleCommand implements CommandExecutor {

    private final JavaPlugin plugin;

    public RuleCommand(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        List<String> rules = plugin.getConfig().getStringList("rules");
        sender.sendMessage("§6§lRègles du serveur");
        for (int i = 0; i < rules.size(); i++) {
            sender.sendMessage("§e" + (i + 1) + ". §f" + rules.get(i));
        }
        return true;
    }
}
