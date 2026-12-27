package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
import com.example.baseplugin.clan.Clan;
import com.example.baseplugin.clan.ClanManager;
import com.example.baseplugin.stats.PlayerStats;
import com.example.baseplugin.stats.StatsManager;
import com.example.baseplugin.util.MoneyFormat;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * /clan remove|give|set <money|bank|role|villeclaims> <valeur> [pseudo]  (ops)
 * - money : argent du joueur (pseudo) ou de tout le clan si pas de pseudo (clan du pseudo, ou ton clan).
 * - bank : banque du clan (le pseudo sert à trouver le clan ; sinon ton clan).
 * - role : rang de ville (Maire, Second, Gradé, Habitant) du joueur, ou de tout le clan.
 * - villeclaims : bonus de chunks claimables de la ville du clan (remove/give/set).
 * Interception de la commande /clan (BasePlugin gère /clan : ce plugin passe devant pour les ops).
 */
public final class ClanAdminManager implements Listener {

    private static final List<String> RANKS = List.of("Maire", "Second", "Gradé", "Habitant");

    private final BasePlugin base;
    private final VilleManager villes;
    private final ClanManager clans;
    private final StatsManager stats;

    public ClanAdminManager(BasePlugin base, VilleManager villes) {
        this.base = base;
        this.villes = villes;
        this.clans = base.getClanManager();
        this.stats = base.getStatsManager();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerCommand(PlayerCommandPreprocessEvent e) {
        String msg = e.getMessage().trim();
        if (!msg.toLowerCase(Locale.ROOT).startsWith("/clan ")) return;
        Player p = e.getPlayer();
        if (!p.isOp()) return;
        String[] t = msg.split("\\s+");
        if (t.length < 2 || !List.of("remove", "give", "set").contains(t[1].toLowerCase(Locale.ROOT))) return;
        e.setCancelled(true);
        handle(p, Arrays.copyOfRange(t, 1, t.length));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onConsole(ServerCommandEvent e) {
        String cmd = e.getCommand().trim();
        if (!cmd.toLowerCase(Locale.ROOT).startsWith("clan ")) return;
        String[] t = cmd.split("\\s+");
        if (t.length < 2 || !List.of("remove", "give", "set").contains(t[1].toLowerCase(Locale.ROOT))) return;
        e.setCancelled(true);
        handle(e.getSender(), Arrays.copyOfRange(t, 1, t.length));
    }

    /** args : <remove|give|set> <type> <valeur> [pseudo] */
    private void handle(CommandSender sender, String[] a) {
        if (a.length < 3) {
            sender.sendMessage("§cUsage : /clan <remove|give|set> <money|bank|role|villeclaims> <valeur> [pseudo]");
            return;
        }
        String action = a[0].toLowerCase(Locale.ROOT);
        String type = a[1].toLowerCase(Locale.ROOT);
        String value = a[2];
        String pseudo = a.length >= 4 ? a[3] : null;

        // Clan concerné : celui du pseudo, sinon celui de l'émetteur
        Clan clan = null;
        if (pseudo != null) {
            OfflinePlayer target = Bukkit.getOfflinePlayer(pseudo);
            clan = clans.clanOf(target.getUniqueId());
        } else if (sender instanceof Player me) {
            clan = clans.clanOf(me.getUniqueId());
        }

        switch (type) {
            case "money" -> {
                double amount = parse(sender, value);
                if (Double.isNaN(amount)) return;
                List<UUID> ids = pseudo != null ? List.of(Bukkit.getOfflinePlayer(pseudo).getUniqueId()) : membersOf(clan);
                if (ids.isEmpty()) { sender.sendMessage("§cAucun joueur ciblé (pas de pseudo et pas de clan)."); return; }
                for (UUID id : ids) {
                    PlayerStats ps = stats.get(id);
                    double now = ps.getMoney();
                    ps.setMoney(apply(action, now, amount));
                }
                stats.save();
                sender.sendMessage("§aArgent " + action + " : " + MoneyFormat.formatMoney(amount) + " pour " + ids.size() + " joueur(s).");
            }
            case "bank" -> {
                if (clan == null) { sender.sendMessage("§cAucun clan trouvé (donne un pseudo de membre)."); return; }
                double amount = parse(sender, value);
                if (Double.isNaN(amount)) return;
                String key = clan.name().toLowerCase(Locale.ROOT);
                double now = clans.bankBalance(key);
                double target = apply(action, now, amount);
                if (target < now) clans.withdrawBank(key, now - target);
                else clans.depositBank(key, target - now);
                sender.sendMessage("§aBanque de " + clan.name() + " : " + MoneyFormat.formatMoney(clans.bankBalance(key)));
            }
            case "role" -> {
                if (clan == null) { sender.sendMessage("§cAucun clan trouvé (donne un pseudo de membre)."); return; }
                if (!RANKS.contains(value)) { sender.sendMessage("§cRang : Maire, Second, Gradé ou Habitant."); return; }
                List<UUID> ids = pseudo != null ? List.of(Bukkit.getOfflinePlayer(pseudo).getUniqueId()) : membersOf(clan);
                for (UUID id : ids) villes.setRankOf(clan.name().toLowerCase(Locale.ROOT), id, value);
                sender.sendMessage("§aRang " + value + " appliqué à " + ids.size() + " joueur(s).");
            }
            case "villeclaims" -> {
                if (clan == null) { sender.sendMessage("§cAucun clan trouvé (donne un pseudo de membre)."); return; }
                double amount = parse(sender, value);
                if (Double.isNaN(amount)) return;
                String key = clan.name().toLowerCase(Locale.ROOT);
                if (!villes.hasVille(key)) { sender.sendMessage("§cCe clan n'a pas de ville."); return; }
                int now = villes.bonusClaimsOf(key);
                int target = (int) apply(action, now, amount);
                villes.addBonusClaims(key, target - now);
                sender.sendMessage("§aChunks bonus de " + clan.name() + " : " + villes.bonusClaimsOf(key));
            }
            default -> sender.sendMessage("§cType inconnu : money, bank, role ou villeclaims.");
        }
    }

    private static double apply(String action, double now, double amount) {
        return switch (action) {
            case "give" -> now + amount;
            case "remove" -> Math.max(0, now - amount);
            default -> Math.max(0, amount);
        };
    }

    private static double parse(CommandSender sender, String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            sender.sendMessage("§cLa valeur doit être un nombre.");
            return Double.NaN;
        }
    }

    private static List<UUID> membersOf(Clan clan) {
        return clan == null ? List.of() : clan.members();
    }
}
