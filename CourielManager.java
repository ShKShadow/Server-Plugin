package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Courriel : texte + objets, même pour un joueur hors ligne.
 * /couriel objets <pseudo>        : ouvre une interface, tu y poses les objets (ferme pour valider)
 * /couriel envoyer <pseudo> <texte> : envoie le texte, les objets de l'interface et l'objet en main
 * /couriel boite                  : ouvre ta boîte (clic = récupère le message et les objets)
 */
public final class CourielManager implements CommandExecutor, Listener {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private static final String SEP = "\t";

    private final JavaPlugin plugin;
    private final File file;
    private final YamlConfiguration data;
    /** Objets posés dans l'interface, en attente d'envoi (par expéditeur). */
    private final Map<UUID, List<ItemStack>> pending = new HashMap<>();

    private static final class InboxHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private static final class ComposeHolder implements InventoryHolder {
        final UUID sender;

        ComposeHolder(UUID sender) {
            this.sender = sender;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public CourielManager(JavaPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "courriels.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        if (args.length == 0) {
            p.sendMessage("§cUsage : /couriel objets <pseudo> | envoyer <pseudo> <texte> | boite");
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "boite" -> openInbox(p);
            case "objets" -> {
                if (args.length != 2) {
                    p.sendMessage("§cUsage : /couriel objets <pseudo>");
                    return true;
                }
                Inventory inv = Bukkit.createInventory(new ComposeHolder(p.getUniqueId()), 27,
                        Component.text("Objets pour " + args[1] + " (ferme pour valider)", NamedTextColor.GOLD, TextDecoration.BOLD));
                for (ItemStack it : pending.getOrDefault(p.getUniqueId(), List.of())) inv.addItem(it);
                p.openInventory(inv);
            }
            case "envoyer" -> {
                if (args.length < 3) {
                    p.sendMessage("§cUsage : /couriel envoyer <pseudo> <texte>");
                    return true;
                }
                send(p, args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            }
            default -> p.sendMessage("§cUsage : /couriel objets <pseudo> | envoyer <pseudo> <texte> | boite");
        }
        return true;
    }

    private void send(Player p, String target, String text) {
        var offline = Bukkit.getOfflinePlayer(target);
        if (!offline.hasPlayedBefore() && !offline.isOnline()) {
            p.sendMessage("§cCe joueur n'a jamais joué sur le serveur.");
            return;
        }
        List<String> encoded = new ArrayList<>();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!hand.getType().isAir()) {
            encoded.add(Base64.getEncoder().encodeToString(hand.serializeAsBytes()));
            p.getInventory().setItemInMainHand(null);
        }
        for (ItemStack it : takePending(p)) encoded.add(Base64.getEncoder().encodeToString(it.serializeAsBytes()));

        String stamp = LocalDateTime.now(ZoneId.systemDefault()).format(FORMAT);
        String encodedText = Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
        UUID to = offline.getUniqueId();
        List<String> mails = new ArrayList<>(data.getStringList("mail." + to));
        mails.add(p.getName() + SEP + stamp + SEP + encodedText + SEP + String.join(",", encoded));
        data.set("mail." + to, mails);
        save();
        p.sendMessage("§aCourriel envoyé à " + target + (encoded.isEmpty() ? "." : " avec " + encoded.size() + " objet(s)."));
        Player online = Bukkit.getPlayer(to);
        if (online != null) online.sendMessage(Component.text("Tu as reçu un courriel de " + p.getName() + " : /couriel boite", NamedTextColor.GOLD));
    }

    private List<ItemStack> takePending(Player p) {
        List<ItemStack> list = pending.remove(p.getUniqueId());
        return list == null ? List.of() : list;
    }

    @EventHandler
    public void onComposeClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof ComposeHolder h)) return;
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack it : e.getInventory().getContents()) {
            if (it != null && !it.getType().isAir()) items.add(it.clone());
        }
        if (items.isEmpty()) pending.remove(h.sender);
        else pending.put(h.sender, items);
        Player p = Bukkit.getPlayer(h.sender);
        if (p != null) p.sendMessage("§7" + items.size() + " objet(s) prêts. Envoie avec /couriel envoyer <pseudo> <texte>.");
    }

    private void openInbox(Player p) {
        List<String> mails = data.getStringList("mail." + p.getUniqueId());
        Inventory inv = Bukkit.createInventory(new InboxHolder(), 54,
                Component.text("Boîte de courriels (" + mails.size() + ")", NamedTextColor.DARK_AQUA, TextDecoration.BOLD));
        for (int i = 0; i < mails.size() && i < 54; i++) {
            String[] parts = mails.get(i).split(SEP, 4);
            if (parts.length < 4) continue;
            ItemStack paper = new ItemStack(Material.PAPER);
            ItemMeta meta = paper.getItemMeta();
            meta.displayName(Component.text("De " + parts[0] + " (" + parts[1] + ")", NamedTextColor.YELLOW, TextDecoration.BOLD));
            String text = new String(Base64.getDecoder().decode(parts[2]), StandardCharsets.UTF_8);
            int count = parts[3].isEmpty() ? 0 : parts[3].split(",").length;
            List<Component> lore = new ArrayList<>();
            lore.add(Component.text(text, NamedTextColor.WHITE));
            lore.add(Component.text(count == 0 ? "Pas d'objet" : count + " objet(s) : clic pour les récupérer", NamedTextColor.GRAY));
            meta.lore(lore);
            paper.setItemMeta(meta);
            inv.setItem(i, paper);
        }
        p.openInventory(inv);
    }

    @EventHandler
    public void onInboxClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof InboxHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        String key = "mail." + p.getUniqueId();
        List<String> mails = new ArrayList<>(data.getStringList(key));
        int index = e.getSlot();
        if (index < 0 || index >= mails.size()) return;

        String[] parts = mails.remove(index).split(SEP, 4);
        if (parts.length < 4) return;
        String text = new String(Base64.getDecoder().decode(parts[2]), StandardCharsets.UTF_8);
        p.sendMessage(Component.text("[Courriel de " + parts[0] + "] " + text, NamedTextColor.GOLD));
        if (!parts[3].isEmpty()) {
            for (String enc : parts[3].split(",")) {
                try {
                    p.getInventory().addItem(ItemStack.deserializeBytes(Base64.getDecoder().decode(enc)));
                } catch (Exception ex) {
                    p.sendMessage(Component.text("Un objet n'a pas pu être récupéré.", NamedTextColor.RED));
                }
            }
        }
        data.set(key, mails);
        save();
        p.closeInventory();
        p.sendMessage(Component.text("Courriel récupéré.", NamedTextColor.GREEN));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        int count = data.getStringList("mail." + p.getUniqueId()).size();
        if (count == 0) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> p.sendMessage(
                Component.text("Tu as " + count + " courriel(s). Fais /couriel boite pour les trouver.", NamedTextColor.GOLD)), 40L);
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Impossible de sauvegarder courriels.yml : " + ex.getMessage());
        }
    }
}
