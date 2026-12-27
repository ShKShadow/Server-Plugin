package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.WorldCreator;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

/**
 * Monde évènement. /event (joueurs) : y aller si ouvert. /event ouvrir|fermer (ops). /event leave : repartir.
 * Dans ce monde : pas l'inventaire normal (il est mis de côté) et aucune commande sauf /event leave.
 * Les ops peuvent y aller même fermé.
 */
public final class EventWorldManager implements CommandExecutor, Listener {

    private static final String WORLD = "evenement";
    private final JavaPlugin plugin;
    private final File stateFile;
    private final YamlConfiguration state;
    private final File invFile;
    private final YamlConfiguration inv;

    public EventWorldManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.stateFile = new File(plugin.getDataFolder(), "event-monde.yml");
        this.state = YamlConfiguration.loadConfiguration(stateFile);
        this.invFile = new File(plugin.getDataFolder(), "event-inventaires.yml");
        this.inv = YamlConfiguration.loadConfiguration(invFile);
    }

    private boolean isOpen() {
        return state.getBoolean("ouvert", false);
    }

    private void setOpen(boolean open) {
        state.set("ouvert", open);
        try { state.save(stateFile); } catch (IOException e) { plugin.getLogger().severe("event-monde.yml : " + e.getMessage()); }
    }

    private World world() {
        World w = Bukkit.getWorld(WORLD);
        return w != null ? w : Bukkit.createWorld(new WorldCreator(WORLD));
    }

    private static boolean inEvent(Player p) {
        return p.getWorld().getName().equals(WORLD);
    }

    /** Met l'inventaire du joueur de côté (en base64) et le vide. */
    private void stash(Player p) {
        if (inv.contains(p.getUniqueId().toString())) return;
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            BukkitObjectOutputStream out = new BukkitObjectOutputStream(bytes);
            out.writeObject(p.getInventory().getContents());
            out.close();
            inv.set(p.getUniqueId().toString(), Base64.getEncoder().encodeToString(bytes.toByteArray()));
            inv.save(invFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Impossible de mettre l'inventaire de côté : " + e.getMessage());
            return;
        }
        p.getInventory().clear();
    }

    /** Rend l'inventaire mis de côté. */
    private void restore(Player p) {
        String data = inv.getString(p.getUniqueId().toString());
        if (data == null) return;
        try {
            BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(data)));
            ItemStack[] items = (ItemStack[]) in.readObject();
            in.close();
            p.getInventory().clear();
            p.getInventory().setContents(items);
            inv.set(p.getUniqueId().toString(), null);
            inv.save(invFile);
        } catch (Exception e) {
            plugin.getLogger().severe("Impossible de rendre l'inventaire de " + p.getName() + " : " + e.getMessage());
        }
    }

    private void leave(Player p) {
        restore(p);
        p.setGameMode(GameMode.SURVIVAL);
        p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Réservé aux joueurs."); return true; }
        String a = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        if (a.equals("ouvrir") || a.equals("fermer")) {
            if (!p.isOp()) { p.sendMessage(Component.text("Réservé aux ops.", NamedTextColor.RED)); return true; }
            setOpen(a.equals("ouvrir"));
            if (isOpen()) {
                Bukkit.broadcast(Component.text("Le monde évènement est OUVERT ! Tape /event pour y aller.", NamedTextColor.GOLD));
            } else {
                Bukkit.broadcast(Component.text("Le monde évènement est fermé.", NamedTextColor.GRAY));
                for (Player other : Bukkit.getOnlinePlayers()) {
                    if (inEvent(other) && !other.isOp()) leave(other);
                }
            }
            return true;
        }
        if (a.equals("leave")) {
            if (inEvent(p)) leave(p);
            else p.sendMessage(Component.text("Tu n'es pas dans le monde évènement.", NamedTextColor.GRAY));
            return true;
        }
        if (args.length == 0) {
            if (!isOpen() && !p.isOp()) { p.sendMessage(Component.text("Le monde évènement est fermé.", NamedTextColor.RED)); return true; }
            if (inEvent(p)) { p.sendMessage(Component.text("Tu es déjà dans le monde évènement.", NamedTextColor.GRAY)); return true; }
            World w = world();
            if (!p.isOp()) stash(p);
            p.teleport(w.getSpawnLocation());
            p.sendMessage(Component.text("Bienvenue dans le monde évènement. Tape /event leave pour repartir.", NamedTextColor.GOLD));
            return true;
        }
        return false; // /event <nom> <couleur> <durée> : ancien boss bar (géré ailleurs)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommandBlock(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!inEvent(p) || p.isOp()) return;
        String m = e.getMessage().trim().toLowerCase(Locale.ROOT);
        if (m.equals("/event leave") || m.equals("/event")) return;
        e.setCancelled(true);
        p.sendMessage(Component.text("Aucune commande dans le monde évènement. Tape /event leave pour repartir.", NamedTextColor.RED));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (inEvent(p) && !p.isOp()) {
            restore(p);
            p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (inEvent(p) && !p.isOp()) {
            restore(p);
            p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
        }
    }
}
