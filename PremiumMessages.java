package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Messages de connexion et déconnexion personnalisés pour les premium et premium+. */
public final class PremiumMessages implements Listener {

    private final PremiumManager premium;

    public PremiumMessages(PremiumManager premium) {
        this.premium = premium;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        String tier = premium.tierOf(p.getUniqueId());
        if (tier == null) return;
        String n = p.getName();
        if (tier.equals("premium+")) e.joinMessage(Component.text(n + " est descendu des cieux", NamedTextColor.AQUA, TextDecoration.BOLD));
        else e.joinMessage(Component.text(n + " est sorti de son tombeau", NamedTextColor.GOLD, TextDecoration.BOLD));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        String tier = premium.tierOf(p.getUniqueId());
        if (tier == null) return;
        String n = p.getName();
        if (tier.equals("premium+")) e.quitMessage(Component.text(n + " s'envole vers les étoiles ✦", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
        else e.quitMessage(Component.text(n + " est rentré dans son tombeau", NamedTextColor.DARK_GRAY, TextDecoration.BOLD));
    }
}
