package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
import com.example.baseplugin.stats.PlayerStats;
import com.example.baseplugin.util.MoneyFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.concurrent.ThreadLocalRandom;

/**
 * /casino <montant> : pari. Gagner = recevoir le double de la mise (gain net = mise).
 * Perdre = perdre la mise. Chance de base 45 %, +1 % par million parié (max 60 %).
 * Mise >= 1 000 000 $ et victoire : +10 rubis.
 */
public final class CasinoManager implements CommandExecutor {

    private final BasePlugin base;
    private final RubisManager rubis;

    public CasinoManager(BasePlugin base, RubisManager rubis) {
        this.base = base;
        this.rubis = rubis;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Réservé aux joueurs."); return true; }
        if (args.length != 1) { p.sendMessage(Component.text("Usage : /casino <montant>", NamedTextColor.RED)); return true; }
        double bet;
        try {
            bet = Double.parseDouble(args[0].replace(",", "."));
        } catch (NumberFormatException e) {
            p.sendMessage(Component.text("Montant invalide.", NamedTextColor.RED));
            return true;
        }
        if (bet <= 0) { p.sendMessage(Component.text("La mise doit être positive.", NamedTextColor.RED)); return true; }
        PlayerStats ps = base.getStatsManager().get(p.getUniqueId());
        if (ps.getMoney() < bet) {
            p.sendMessage(Component.text("Tu n'as pas assez d'argent.", NamedTextColor.RED));
            return true;
        }
        double chance = 0.45 + Math.min(0.15, (bet / 1_000_000.0) * 0.01);
        boolean win = ThreadLocalRandom.current().nextDouble() < chance;
        if (win) {
            ps.setMoney(ps.getMoney() + bet);
            p.sendMessage(Component.text("Gagné ! +" + MoneyFormat.formatMoney(bet) + " (chance " + Math.round(chance * 100) + " %)", NamedTextColor.GREEN));
            if (bet >= 1_000_000.0) {
                rubis.set(p.getUniqueId(), rubis.get(p.getUniqueId()) + 10);
                rubis.refresh(p);
                p.sendMessage(Component.text("+10 rubis (mise de 1 M$ ou plus).", NamedTextColor.LIGHT_PURPLE));
            }
        } else {
            ps.setMoney(ps.getMoney() - bet);
            p.sendMessage(Component.text("Perdu... -" + MoneyFormat.formatMoney(bet) + " (chance " + Math.round(chance * 100) + " %)", NamedTextColor.RED));
        }
        base.getStatsManager().save();
        return true;
    }
}
