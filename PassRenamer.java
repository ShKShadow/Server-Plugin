package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;
import java.util.Map;

/**
 * /renommerpass (op) : renomme les pièces du passe déjà obtenues par les joueurs connectés.
 * Ancien nom -> nouveau nom. Ne touche qu'aux objets portant la rareté "Saison 1".
 */
public final class PassRenamer implements CommandExecutor {

    /** Anciens noms -> nouveaux noms (abonnements premium ET passe de combat). */
    private static final Map<String, String> RENAMES = Map.ofEntries(
            Map.entry("Armure premium", "Armure du Voyageur"),
            // Passe de combat : ensemble diamant (niveaux 6 à 12)
            Map.entry("Heaume du Passe", "Heaume de l'Aube Céleste"),
            Map.entry("Plastron du Passe", "Cuirasse de l'Aube Céleste"),
            Map.entry("Jambières du Passe", "Jambières de l'Aube Céleste"),
            Map.entry("Bottes du Passe", "Bottes de l'Aube Céleste"),
            // Passe de combat : ensemble netherite (niveaux 25 à 35)
            Map.entry("Couronne du Passe", "Couronne des Ombres Éternelles"),
            Map.entry("Cuirasse Éternelle", "Cuirasse des Ombres Éternelles"),
            Map.entry("Grèves du Néant", "Grèves du Crépuscule"),
            Map.entry("Pas du Néant", "Pas du Crépuscule"));

    private final PremiumManager premium;

    public PassRenamer(PremiumManager premium) {
        this.premium = premium;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.isOp()) { sender.sendMessage("Réservé aux ops."); return true; }
        int changed = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            ItemStack[] contents = p.getInventory().getContents();
            for (int i = 0; i < contents.length; i++) {
                ItemStack it = contents[i];
                if (it == null || !it.hasItemMeta()) continue;
                if (rename(it)) { p.getInventory().setItem(i, it); changed++; }
            }
        }
        sender.sendMessage("§a" + changed + " pièce(s) du passe renommée(s).");
        return true;
    }

    /** Renomme l'objet s'il porte la rareté Saison 1 et un ancien nom du passe. */
    private static boolean rename(ItemStack it) {
        ItemMeta meta = it.getItemMeta();
        if (meta.displayName() == null) return false;
        String name = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
        String nouveau = RENAMES.get(name);
        if (nouveau == null) return false;
        boolean plus = nouveau.contains("Éternel") || nouveau.contains("Ombres") || nouveau.contains("Crépuscule") || nouveau.contains("Aube");
        meta.displayName(plus ? PremiumManager.rainbow(nouveau)
                : Component.text(nouveau, NamedTextColor.GOLD, TextDecoration.BOLD));
        it.setItemMeta(meta);
        return true;
    }
}
