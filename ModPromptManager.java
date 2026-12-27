package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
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

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.UUID;

/**
 * À la connexion, propose d'installer le mod Dream Displays (côté joueur) avec des boutons
 * selon le launcher. Les boutons ouvrent les pages de téléchargement : le serveur ne peut pas
 * installer un mod sur le PC du joueur.
 *
 * /dreamok              : le joueur confirme qu'il a déjà le mod (le message ne revient plus)
 * /dreamok reset <pseudo> : (ops) redemande l'installation à ce joueur
 */
public final class ModPromptManager implements CommandExecutor, Listener {

    private static final String MOD_PAGE = "https://modrinth.com/mod/dreamdisplays";
    private static final String FABRIC_INSTALLER = "https://fabricmc.net/use/installer/";
    private static final String NEOFORGE = "https://neoforged.net/";
    private static final String LUNAR = "https://www.lunarclient.com/";
    private static final String TLAUNCHER = "https://t-launcher.com/";

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;

    public ModPromptManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "mods.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (data.getBoolean("done." + p.getUniqueId(), false)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) send(p);
        }, 80L);
    }

    private void send(Player p) {
        String brand = p.getClientBrandName();
        String detected = brand == null ? "inconnu" : brand;

        p.sendMessage(Component.text("[Dream Displays] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                .append(Component.text("Pour voir les vidéos des écrans, installe le mod Dream Displays.",
                        NamedTextColor.YELLOW)));
        p.sendMessage(Component.text("Launcher détecté : " + detected, NamedTextColor.GRAY));
        p.sendMessage(Component.text("Choisis ton launcher :", NamedTextColor.WHITE));

        p.sendMessage(Component.text("  ").append(button("Fabric", FABRIC_INSTALLER,
                "Installe Fabric Loader, puis mets le mod Dream Displays dans le dossier mods")));
        p.sendMessage(Component.text("  ").append(button("NeoForge", NEOFORGE,
                "Version NeoForge du mod (si tu utilises NeoForge)")));
        p.sendMessage(Component.text("  ").append(button("T-Launcher", TLAUNCHER,
                "Installe Fabric avec T-Launcher, puis ajoute le mod Dream Displays")));
        p.sendMessage(Component.text("  ").append(button("Lunar", LUNAR,
                "Ajoute le mod Dream Displays via le gestionnaire de mods de Lunar")));
        p.sendMessage(Component.text("  ").append(Component.text("[Forge]", NamedTextColor.DARK_GRAY)
                .hoverEvent(HoverEvent.showText(Component.text("Dream Displays n'est pas disponible pour Forge")))));

        p.sendMessage(Component.text("  ").append(button("OK, télécharger le mod", MOD_PAGE,
                "Ouvre la page Modrinth de Dream Displays")));
        p.sendMessage(Component.text("  ").append(Component.text("[J'ai déjà le mod]", NamedTextColor.GREEN, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/dreamok"))
                .hoverEvent(HoverEvent.showText(Component.text("Ce message ne reviendra plus")))));
    }

    private static Component button(String label, String url, String hover) {
        return Component.text("[" + label + "]", NamedTextColor.AQUA, TextDecoration.BOLD)
                .clickEvent(ClickEvent.openUrl(url))
                .hoverEvent(HoverEvent.showText(Component.text(hover)))
                .append(Component.text("  "));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
            if (!sender.hasPermission("serverplugin.givenuke")) {
                sender.sendMessage("§cTu n'as pas la permission.");
                return true;
            }
            UUID id = Bukkit.getOfflinePlayer(args[1]).getUniqueId();
            data.set("done." + id, null);
            save();
            sender.sendMessage("§aLe message d'installation reviendra à " + args[1] + ".");
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        data.set("done." + p.getUniqueId(), true);
        save();
        p.sendMessage("§aMerci ! Ce message ne reviendra plus.");
        return true;
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder mods.yml : " + e.getMessage());
        }
    }
}
