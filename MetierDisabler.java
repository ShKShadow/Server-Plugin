package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.util.Locale;

/** Désactive l'ancien /metier (BasePlugin) pour tout le monde, tout le temps. Le nouveau est /metiers. */
public final class MetierDisabler implements Listener {

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String m = e.getMessage().trim().toLowerCase(Locale.ROOT);
        if (m.equals("/metier") || m.startsWith("/metier ")) {
            e.setCancelled(true);
            e.getPlayer().sendMessage(Component.text("Cette commande n'existe plus. Utilise /metiers.", NamedTextColor.RED));
        }
    }
}
