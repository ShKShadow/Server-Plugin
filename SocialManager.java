package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
import com.example.baseplugin.stats.PlayerStats;
import com.example.baseplugin.stats.StatsManager;
import com.example.baseplugin.util.MoneyFormat;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Commandes sociales et banque.
 * /gel <pseudo>                 (ops) : bloque les mouvements (toggle)
 * /mute chat <pseudo>           (ops) : coupe le chat (toggle)
 * /bloque <pseudo>              : ne plus voir le chat de ce joueur (toggle)
 * /tpahere <pseudo>             : demande au joueur de venir à toi
 * /tpahereaccept               : accepte la demande
 * /atm                         : solde ; /atm depot|retrait <montant>
 * /eventprogram "annonce" "nom" "lieu" "date"  (ops)
 */
public final class SocialManager implements CommandExecutor, Listener {

    private static final Pattern ARG = Pattern.compile("\"([^\"]*)\"|(\\S+)");
    private static final long TPA_TIMEOUT_MS = 60_000L;

    private final JavaPlugin plugin;
    private final StatsManager stats;
    private final File file;
    private final YamlConfiguration data;
    private final Set<UUID> frozen = new HashSet<>();
    private final Map<UUID, UUID> tpaHere = new HashMap<>();
    private final Map<UUID, Long> tpaTime = new HashMap<>();

    public SocialManager(JavaPlugin plugin, BasePlugin base) {
        this.plugin = plugin;
        this.stats = base.getStatsManager();
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "social.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de sauvegarder social.yml : " + e.getMessage());
        }
    }

    private boolean isMuted(UUID id) {
        return data.getStringList("muted").contains(id.toString());
    }

    private boolean isBlocked(UUID viewer, UUID sender) {
        return data.getStringList("blocked." + viewer).contains(sender.toString());
    }

    private double bank(UUID id) {
        return data.getDouble("atm." + id, 0.0);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase(Locale.ROOT);

        if (name.equals("gel") || name.equals("mute") || name.equals("eventprogram")) {
            if (!sender.hasPermission("serverplugin.staff.social")) {
                sender.sendMessage("§cTu n'as pas la permission.");
                return true;
            }
        }

        switch (name) {
            case "gel" -> toggleFreeze(sender, args);
            case "mute" -> toggleMute(sender, args);
            case "bloque" -> toggleBlock(sender, args);
            case "tpahere" -> tpaHere(sender, args);
            case "tpahereaccept" -> acceptTpaHere(sender);
            case "atm" -> atm(sender, args);
            case "eventprogram" -> eventProgram(sender, args);
            default -> { }
        }
        return true;
    }

    private Player target(CommandSender sender, String[] args) {
        if (args.length < 1) {
            sender.sendMessage("§cIl manque le pseudo.");
            return null;
        }
        Player t = Bukkit.getPlayerExact(args[args.length - 1]);
        if (t == null) sender.sendMessage("§cJoueur introuvable (il doit être connecté).");
        return t;
    }

    private void toggleFreeze(CommandSender sender, String[] args) {
        Player t = target(sender, args);
        if (t == null) return;
        if (frozen.remove(t.getUniqueId())) {
            sender.sendMessage("§a" + t.getName() + " est dégelé.");
            t.sendMessage(Component.text("Tu peux à nouveau bouger.", NamedTextColor.GREEN));
        } else {
            frozen.add(t.getUniqueId());
            sender.sendMessage("§b" + t.getName() + " est gelé.");
            t.sendMessage(Component.text("Tu es gelé par un admin.", NamedTextColor.AQUA));
        }
    }

    private void toggleMute(CommandSender sender, String[] args) {
        if (args.length < 2 || !args[0].equalsIgnoreCase("chat")) {
            sender.sendMessage("§cUsage : /mute chat <pseudo>");
            return;
        }
        Player t = target(sender, args);
        if (t == null) return;
        List<String> muted = new ArrayList<>(data.getStringList("muted"));
        if (muted.remove(t.getUniqueId().toString())) {
            sender.sendMessage("§a" + t.getName() + " peut à nouveau parler.");
        } else {
            muted.add(t.getUniqueId().toString());
            sender.sendMessage("§c" + t.getName() + " est muet dans le chat.");
        }
        data.set("muted", muted);
        save();
    }

    private void toggleBlock(CommandSender sender, String[] args) {
        if (!(sender instanceof Player me)) return;
        if (args.length != 1) {
            me.sendMessage("§cUsage : /bloque <pseudo>");
            return;
        }
        UUID other = Bukkit.getOfflinePlayer(args[0]).getUniqueId();
        if (other.equals(me.getUniqueId())) {
            me.sendMessage("§cTu ne peux pas te bloquer toi-même.");
            return;
        }
        String path = "blocked." + me.getUniqueId();
        List<String> list = new ArrayList<>(data.getStringList(path));
        if (list.remove(other.toString())) {
            me.sendMessage("§a" + args[0] + " n'est plus bloqué.");
        } else {
            list.add(other.toString());
            me.sendMessage("§e" + args[0] + " est bloqué : tu ne verras plus son chat.");
        }
        data.set(path, list);
        save();
    }

    private void tpaHere(CommandSender sender, String[] args) {
        if (!(sender instanceof Player me)) return;
        Player t = target(sender, args);
        if (t == null) return;
        if (t.equals(me)) {
            me.sendMessage("§cTu ne peux pas te téléporter à toi-même.");
            return;
        }
        tpaHere.put(t.getUniqueId(), me.getUniqueId());
        tpaTime.put(t.getUniqueId(), System.currentTimeMillis());
        me.sendMessage("§aDemande envoyée à " + t.getName() + ".");
        t.sendMessage(Component.text(me.getName() + " te demande de venir à lui. ", NamedTextColor.YELLOW)
                .append(Component.text("[Accepter]", NamedTextColor.GREEN, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.runCommand("/tpahereaccept"))));
    }

    private void acceptTpaHere(CommandSender sender) {
        if (!(sender instanceof Player me)) return;
        UUID requester = tpaHere.remove(me.getUniqueId());
        Long time = tpaTime.remove(me.getUniqueId());
        if (requester == null || time == null || System.currentTimeMillis() - time > TPA_TIMEOUT_MS) {
            me.sendMessage("§cAucune demande en attente.");
            return;
        }
        Player asker = Bukkit.getPlayer(requester);
        if (asker == null) {
            me.sendMessage("§cLe joueur n'est plus connecté.");
            return;
        }
        me.teleport(asker.getLocation());
        me.sendMessage("§aTu as rejoint " + asker.getName() + ".");
        asker.sendMessage("§a" + me.getName() + " est arrivé.");
    }

    private void atm(CommandSender sender, String[] args) {
        if (!(sender instanceof Player me)) return;
        PlayerStats ps = stats.get(me.getUniqueId());
        if (args.length == 0) {
            me.sendMessage("§eArgent : §f" + MoneyFormat.formatMoney(ps.getMoney())
                    + " §8| §eBanque : §f" + MoneyFormat.formatMoney(bank(me.getUniqueId())));
            me.sendMessage("§7/atm depot <montant> ou /atm retrait <montant>");
            return;
        }
        if (args.length != 2) {
            me.sendMessage("§cUsage : /atm depot|retrait <montant>");
            return;
        }
        double amount;
        try {
            amount = Double.parseDouble(args[1]);
        } catch (NumberFormatException e) {
            me.sendMessage("§cMontant invalide.");
            return;
        }
        if (amount <= 0) {
            me.sendMessage("§cLe montant doit être positif.");
            return;
        }
        String key = "atm." + me.getUniqueId();
        if (args[0].equalsIgnoreCase("depot")) {
            if (ps.getMoney() < amount) {
                me.sendMessage("§cPas assez d'argent sur toi.");
                return;
            }
            ps.setMoney(ps.getMoney() - amount);
            data.set(key, bank(me.getUniqueId()) + amount);
        } else if (args[0].equalsIgnoreCase("retrait")) {
            if (bank(me.getUniqueId()) < amount) {
                me.sendMessage("§cPas assez d'argent en banque.");
                return;
            }
            data.set(key, bank(me.getUniqueId()) - amount);
            ps.setMoney(ps.getMoney() + amount);
        } else {
            me.sendMessage("§cUsage : /atm depot|retrait <montant>");
            return;
        }
        stats.save();
        save();
        me.sendMessage("§aBanque : " + MoneyFormat.formatMoney(bank(me.getUniqueId())));
    }

    private void eventProgram(CommandSender sender, String[] args) {
        String joined = String.join(" ", args);
        Matcher m = ARG.matcher(joined);
        List<String> parts = new ArrayList<>();
        while (m.find()) {
            parts.add(m.group(1) != null ? m.group(1) : m.group(2));
        }
        if (parts.size() != 4) {
            sender.sendMessage("§cUsage : /eventprogram \"annonce\" \"nom\" \"lieu\" \"date\"");
            return;
        }
        String announce = parts.get(0), name = parts.get(1), place = parts.get(2), date = parts.get(3);
        List<String> events = new ArrayList<>(data.getStringList("events"));
        events.add(name + " | " + place + " | " + date + " | " + announce);
        data.set("events", events);
        save();
        Bukkit.getOnlinePlayers().forEach(p -> p.sendMessage(
                Component.text("[Évènement] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                        .append(Component.text(name + " — " + place + " le " + date + " : " + announce, NamedTextColor.YELLOW))));
        sender.sendMessage("§aÉvènement programmé.");
    }

    // ---------- Listeners ----------

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (!frozen.contains(e.getPlayer().getUniqueId())) return;
        if (e.getFrom().getX() != e.getTo().getX() || e.getFrom().getZ() != e.getTo().getZ()
                || e.getFrom().getY() != e.getTo().getY()) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onChat(AsyncChatEvent e) {
        Player sender = e.getPlayer();
        if (isMuted(sender.getUniqueId())) {
            e.setCancelled(true);
            sender.sendMessage(Component.text("Tu es muet dans le chat.", NamedTextColor.RED));
            return;
        }
        e.viewers().removeIf(a -> a instanceof Player vp && isBlocked(vp.getUniqueId(), sender.getUniqueId()));
    }
}
