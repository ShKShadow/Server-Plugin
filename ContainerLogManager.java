package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockInventoryHolder;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Logs des blocs : qui a posé, cassé, ouvert un contenant, et quels objets ont été pris ou posés.
 * /containerlogs [page] (op) regarde le bloc visé. Bâton des logs (op) : clic droit sur un bloc.
 * Les logs sont en mémoire (50 entrées par bloc) : ils sont perdus au redémarrage.
 */
public final class ContainerLogManager implements CommandExecutor, Listener {

    private static final int MAX_PAR_BLOC = 50;
    private final JavaPlugin plugin;
    private final NamespacedKey batonKey;
    private final Map<String, List<String>> logs = new HashMap<>();

    public ContainerLogManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.batonKey = new NamespacedKey(plugin, "baton_des_logs");
    }

    private static String keyOf(Block b) {
        return b.getWorld().getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ();
    }

    private void add(Block b, String texte) {
        List<String> l = logs.computeIfAbsent(keyOf(b), k -> new ArrayList<>());
        l.add(java.time.LocalTime.now().withNano(0) + " " + texte);
        if (l.size() > MAX_PAR_BLOC) l.remove(0);
    }

    private static String nom(ItemStack it) {
        return it.getType().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + " x" + it.getAmount();
    }

    public ItemStack createBaton() {
        ItemStack it = new ItemStack(Material.STICK);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text("Bâton des logs", NamedTextColor.AQUA));
        meta.getPersistentDataContainer().set(batonKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        add(e.getBlockPlaced(), e.getPlayer().getName() + " a posé " + e.getBlockPlaced().getType().name().toLowerCase(java.util.Locale.ROOT));
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        add(e.getBlock(), e.getPlayer().getName() + " a cassé " + e.getBlock().getType().name().toLowerCase(java.util.Locale.ROOT));
    }

    @EventHandler
    public void onOpen(InventoryOpenEvent e) {
        if (e.getInventory().getHolder() instanceof BlockInventoryHolder h && e.getPlayer() instanceof Player p) {
            add(h.getBlock(), p.getName() + " a ouvert le contenant");
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!(e.getView().getTopInventory().getHolder() instanceof BlockInventoryHolder h)) return;
        if (e.getClickedInventory() == null || e.getClickedInventory() != e.getView().getTopInventory()) {
            return; // on ne logue que les mouvements dans le contenant lui-même
        }
        ItemStack pris = e.getCurrentItem();
        ItemStack pose = e.getCursor();
        if (pris != null && !pris.getType().isAir()) {
            add(h.getBlock(), p.getName() + " a pris " + nom(pris));
        }
        if (pose != null && !pose.getType().isAir()) {
            add(h.getBlock(), p.getName() + " a posé " + nom(pose));
        }
    }

    @EventHandler
    public void onBatonUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        ItemStack hand = e.getPlayer().getInventory().getItemInMainHand();
        if (!hand.hasItemMeta() || !hand.getItemMeta().getPersistentDataContainer().has(batonKey, PersistentDataType.BYTE)) return;
        e.setCancelled(true);
        montrer(e.getPlayer(), e.getClickedBlock(), 1);
    }

    private void montrer(Player p, Block b, int page) {
        List<String> l = logs.getOrDefault(keyOf(b), List.of());
        if (l.isEmpty()) { p.sendMessage(Component.text("Aucun log pour ce bloc.", NamedTextColor.GRAY)); return; }
        int par = 10;
        int fin = l.size() - (page - 1) * par;
        int debut = Math.max(0, fin - par);
        if (fin <= 0) { p.sendMessage(Component.text("Page inexistante.", NamedTextColor.RED)); return; }
        p.sendMessage(Component.text("Logs du bloc (page " + page + ") :", NamedTextColor.GOLD));
        for (int i = fin - 1; i >= debut; i--) p.sendMessage(Component.text(l.get(i), NamedTextColor.WHITE));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Réservé aux joueurs."); return true; }
        if (!p.isOp()) { p.sendMessage(Component.text("Réservé aux ops.", NamedTextColor.RED)); return true; }
        int page = 1;
        if (args.length == 1) {
            try { page = Math.max(1, Integer.parseInt(args[0])); } catch (NumberFormatException ex) { page = 1; }
        }
        Block b = p.getTargetBlockExact(6);
        if (b == null) { p.sendMessage(Component.text("Regarde un bloc (à moins de 6 blocs).", NamedTextColor.RED)); return true; }
        montrer(p, b, page);
        return true;
    }
}
