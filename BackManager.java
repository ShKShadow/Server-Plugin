package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** /back : renvoie au dernier endroit d'où le joueur s'est téléporté (mémoire, pas de fichier). */
public final class BackManager implements CommandExecutor, Listener {

    private final Map<UUID, Location> dernier = new HashMap<>();

    @EventHandler
    public void onTeleport(PlayerTeleportEvent e) {
        if (e.getFrom().getWorld() == null) return;
        if (e.getFrom().getWorld().getName().equals("evenement")) return;
        // On ne garde pas les téléportations qui sont elles-mêmes un /back
        if (e.getCause() == PlayerTeleportEvent.TeleportCause.PLUGIN || e.getCause() == PlayerTeleportEvent.TeleportCause.COMMAND) {
            dernier.put(e.getPlayer().getUniqueId(), e.getFrom().clone());
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Réservé aux joueurs."); return true; }
        if (p.getWorld().getName().equals("evenement")) {
            p.sendMessage(Component.text("Pas de /back dans le monde évènement.", NamedTextColor.RED));
            return true;
        }
        Location loc = dernier.get(p.getUniqueId());
        if (loc == null) {
            p.sendMessage(Component.text("Aucun endroit à retrouver.", NamedTextColor.RED));
            return true;
        }
        p.teleport(loc);
        p.sendMessage(Component.text("Retour à ta position précédente.", NamedTextColor.GREEN));
        return true;
    }
}
