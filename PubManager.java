package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

/**
 * Pubs des premium+ : /pub <couleur> <message>, /pubdelete, /modpub <couleur> <message>.
 * Diffusion toutes les 40 minutes depuis la création de la pub.
 * Couleurs : rouge, bleu, vert, jaune, orange, violet, blanc, cyan, rainbow.
 */
public final class PubManager implements CommandExecutor {

    private static final long PERIOD_MS = 40L * 60L * 1000L;
    private static final NamedTextColor[] RAINBOW = {NamedTextColor.RED, NamedTextColor.GOLD, NamedTextColor.YELLOW,
            NamedTextColor.GREEN, NamedTextColor.AQUA, NamedTextColor.BLUE, NamedTextColor.LIGHT_PURPLE};

    private final JavaPlugin plugin;
    private final PremiumManager premium;
    private final File file;
    private final YamlConfiguration data;

    public PubManager(JavaPlugin plugin, PremiumManager premium) {
        this.plugin = plugin;
        this.premium = premium;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "pubs.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L * 60, 20L * 60);
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder pubs.yml : " + e.getMessage());
        }
    }

    private static NamedTextColor colorOf(String name) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "rouge" -> NamedTextColor.RED;
            case "bleu" -> NamedTextColor.BLUE;
            case "vert" -> NamedTextColor.GREEN;
            case "jaune" -> NamedTextColor.YELLOW;
            case "orange" -> NamedTextColor.GOLD;
            case "violet" -> NamedTextColor.LIGHT_PURPLE;
            case "blanc" -> NamedTextColor.WHITE;
            case "cyan" -> NamedTextColor.AQUA;
            default -> null;
        };
    }

    /** Message de pub : rainbow lettre par lettre, sinon couleur unique. */
    private static Component styled(String color, String text) {
        if (color.equalsIgnoreCase("rainbow")) {
            Component out = Component.empty();
            for (int i = 0; i < text.length(); i++) {
                out = out.append(Component.text(String.valueOf(text.charAt(i)), RAINBOW[i % RAINBOW.length]));
            }
            return out;
        }
        return Component.text(text, colorOf(color));
    }

    private void tick() {
        ConfigurationSection pubs = data.getConfigurationSection("pubs");
        if (pubs == null) return;
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (String id : pubs.getKeys(false)) {
            long created = pubs.getLong(id + ".created");
            long lastSlot = pubs.getLong(id + ".slot", -1);
            long slot = (now - created) / PERIOD_MS;
            if (slot > lastSlot && now >= created + slot * PERIOD_MS) {
                String color = pubs.getString(id + ".color", "blanc");
                String text = pubs.getString(id + ".text", "");
                String author = pubs.getString(id + ".author", "?");
                Bukkit.getOnlinePlayers().forEach(p -> p.sendMessage(Component.text("[Pub " + author + "] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                        .append(styled(color, text))));
                data.set("pubs." + id + ".slot", slot);
                changed = true;
            }
        }
        if (changed) save();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        String name = cmd.getName().toLowerCase(Locale.ROOT);
        String id = p.getUniqueId().toString();
        if (name.equals("pubdelete")) {
            data.set("pubs." + id, null);
            save();
            p.sendMessage("§aTa pub a été supprimée.");
            return true;
        }
        if (!"premium+".equals(premium.tierOf(p.getUniqueId()))) {
            p.sendMessage("§cRéservé aux premium+.");
            return true;
        }
        if (args.length < 2) {
            p.sendMessage("§cUsage : /" + name + " <couleur|rainbow> <message>");
            return true;
        }
        String color = args[0];
        if (!color.equalsIgnoreCase("rainbow") && colorOf(color) == null) {
            p.sendMessage("§cCouleurs : rouge, bleu, vert, jaune, orange, violet, blanc, cyan, rainbow.");
            return true;
        }
        String text = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        if (name.equals("modpub")) {
            if (!data.contains("pubs." + id)) {
                p.sendMessage("§cTu n'as pas de pub. Utilise /pub.");
                return true;
            }
            data.set("pubs." + id + ".color", color);
            data.set("pubs." + id + ".text", text);
            save();
            p.sendMessage("§aPub modifiée (le timer ne change pas).");
            return true;
        }
        data.set("pubs." + id + ".color", color);
        data.set("pubs." + id + ".text", text);
        data.set("pubs." + id + ".author", p.getName());
        data.set("pubs." + id + ".created", System.currentTimeMillis());
        data.set("pubs." + id + ".slot", -1);
        save();
        p.sendMessage("§aPub créée : elle sera diffusée toutes les 40 minutes.");
        return true;
    }
}
