package fr.monserveur.plugin;

import com.example.baseplugin.BasePlugin;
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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** /bugreport <texte> : envoie un bug. /bugs : panel des rapports, réservé aux devs (grade Dev, Fondateur ou op). */
public final class BugReportManager implements CommandExecutor, Listener {

    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private final JavaPlugin plugin;
    private final BasePlugin base;
    private final File file;
    private final YamlConfiguration data;

    private static final class BugHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    public BugReportManager(JavaPlugin plugin, BasePlugin base) {
        this.plugin = plugin;
        this.base = base;
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "bugs.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    private boolean isDev(Player p) {
        if (p.isOp()) return true;
        String g = base.getGradeManager().gradeName(p);
        return "Dev".equalsIgnoreCase(g) || "Fondateur".equalsIgnoreCase(g);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("bugreport")) {
            if (args.length == 0) {
                p.sendMessage("§cUsage : /bugreport <description du bug>");
                return true;
            }
            String text = String.join(" ", Arrays.copyOfRange(args, 0, args.length));
            List<String> bugs = new ArrayList<>(data.getStringList("bugs"));
            bugs.add(LocalDateTime.now(ZoneId.systemDefault()).format(FORMAT) + "\t" + p.getName() + "\t" + text);
            data.set("bugs", bugs);
            try {
                data.save(file);
            } catch (IOException e) {
                plugin.getLogger().severe("Impossible de sauvegarder bugs.yml : " + e.getMessage());
            }
            p.sendMessage("§aMerci ! Ton bug a été transmis aux devs.");
            return true;
        }
        if (!isDev(p)) {
            p.sendMessage("§cRéservé aux devs.");
            return true;
        }
        List<String> bugs = data.getStringList("bugs");
        Inventory inv = Bukkit.createInventory(new BugHolder(), 54,
                Component.text("Bugs (" + bugs.size() + ")", NamedTextColor.RED, TextDecoration.BOLD));
        for (int i = 0; i < bugs.size() && i < 54; i++) {
            String[] parts = bugs.get(bugs.size() - 1 - i).split("\t", 3);
            if (parts.length < 3) continue;
            ItemStack paper = new ItemStack(Material.PAPER);
            ItemMeta meta = paper.getItemMeta();
            meta.displayName(Component.text(parts[1] + " (" + parts[0] + ")", NamedTextColor.YELLOW, TextDecoration.BOLD));
            meta.lore(List.of(Component.text(parts[2], NamedTextColor.WHITE)));
            paper.setItemMeta(meta);
            inv.setItem(i, paper);
        }
        p.openInventory(inv);
        return true;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof BugHolder) e.setCancelled(true);
    }
}
