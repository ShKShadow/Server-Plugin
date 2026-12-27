package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.TreeType;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.Action;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Objets exaltés et fonctions de confort.
 * - Bague d'invisibilité : invisible tant qu'elle est dans la main gauche (main secondaire).
 * - Hache exaltée : casse un arbre entier (tous les troncs connectés).
 * - /ec : enderchest portable (premium et premium+).  /craft : établi portable (premium et premium+).
 * - /ecreset (ops) : vide les enderchests de tout le monde, sauf Frauptis.
 */
public final class ExtraItemsManager implements CommandExecutor, Listener {

    private static final String RING_ID = "bague_invisibilite";
    private static final String AXE_ID = "hache_exaltee";
    private static final int MAX_TREE_LOGS = 300;
    private static final String KEEP_ENDER = "frauptis";

    private final JavaPlugin plugin;
    private final VilleManager villes;
    private final PremiumManager premium;
    private final NamespacedKey key;
    private final File file;
    private final YamlConfiguration data;
    private final Set<UUID> ringActive = new HashSet<>();

    public ExtraItemsManager(JavaPlugin plugin, VilleManager villes, PremiumManager premium) {
        this.plugin = plugin;
        this.villes = villes;
        this.premium = premium;
        this.key = new NamespacedKey(plugin, "extra_item");
        if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
        this.file = new File(plugin.getDataFolder(), "extra.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::updateRings, 20L, 10L);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::updateHaste, 10L, 10L);
    }

    // ---------- Objets ----------

    public ItemStack createRing() {
        return special(Material.ECHO_SHARD, RING_ID, "Bague d'invisibilité", NamedTextColor.DARK_PURPLE,
                "Tenue dans la main gauche : invisible", "Invisibilité illimitée tant qu'elle est équipée");
    }

    /** Livre enchanté sur un outil/armure à l'enclume : le niveau du livre est appliqué tel quel (sans plafond). */
    @EventHandler
    public void onAnvilBook(org.bukkit.event.inventory.PrepareAnvilEvent e) {
        ItemStack tool = e.getInventory().getFirstItem();
        ItemStack book = e.getInventory().getSecondItem();
        if (tool == null || book == null || tool.getType().isAir()) return;
        if (!(book.getItemMeta() instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta sm)) return;
        if (sm.getStoredEnchants().isEmpty()) return;
        ItemStack out = tool.clone();
        for (java.util.Map.Entry<org.bukkit.enchantments.Enchantment, Integer> en : sm.getStoredEnchants().entrySet()) {
            out.addUnsafeEnchantment(en.getKey(), en.getValue());
        }
        e.setResult(out);
        e.getInventory().setRepairCost(1);
    }

    public ItemStack createBoneMeal() {
        return special(Material.BONE_MEAL, "poudre_os_infinie", "Poudre d'os infinie", NamedTextColor.WHITE,
                "Clic droit sur une pousse ou une culture : niveau maximum", "Ne se consomme pas");
    }

    @EventHandler(ignoreCancelled = true)
    public void onBoneMealUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        if (!"poudre_os_infinie".equals(idOf(e.getPlayer().getInventory().getItemInMainHand()))) return;
        Block b = e.getClickedBlock();
        if (b == null) return;
        TreeType tree = treeOf(b.getType());
        if (tree != null) {
            e.setCancelled(true);
            Material sapling = b.getType();
            b.setType(Material.AIR, false);
            if (!b.getWorld().generateTree(b.getLocation(), tree)) b.setType(sapling, false);
            return;
        }
        if (!(b.getBlockData() instanceof Ageable age)) return;
        e.setCancelled(true);
        age.setAge(age.getMaximumAge());
        b.setBlockData(age, false);
    }

    private static TreeType treeOf(Material m) {
        return switch (m) {
            case OAK_SAPLING -> TreeType.TREE;
            case BIRCH_SAPLING -> TreeType.BIRCH;
            case SPRUCE_SAPLING -> TreeType.REDWOOD;
            case JUNGLE_SAPLING -> TreeType.SMALL_JUNGLE;
            case ACACIA_SAPLING -> TreeType.ACACIA;
            case CHERRY_SAPLING -> TreeType.CHERRY;
            default -> null;
        };
    }

    public ItemStack createAxe() {
        return SpecialLore.apply(special(Material.NETHERITE_AXE, AXE_ID, "Hache Archange", NamedTextColor.DARK_AQUA,
                "Casse un arbre entier d'un coup", "Objet exalté"));
    }

    private ItemStack special(Material material, String id, String name, NamedTextColor color, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, color, TextDecoration.BOLD));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) lines.add(Component.text(l, NamedTextColor.GRAY));
        meta.lore(lines);
        meta.addEnchant(Enchantment.UNBREAKING, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        item.setItemMeta(meta);
        return item;
    }

    private String idOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    public static boolean isRingId(String id) {
        return RING_ID.equals(id);
    }

    public static boolean isAxeId(String id) {
        return AXE_ID.equals(id);
    }

    // ---------- Bague d'invisibilité ----------

    private final java.util.Set<java.util.UUID> hasteOn = new java.util.HashSet<>();

    /** Efficacité > V : vitesse de minage réelle via Haste (vitesse = niveau² + 1 -> amplificateur 5·niveau² − 1). */
    private void updateHaste() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            int lvl = p.getInventory().getItemInMainHand().getEnchantmentLevel(org.bukkit.enchantments.Enchantment.EFFICIENCY);
            if (lvl > 5) {
                int amp = 5 * lvl * lvl - 1;
                p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.HASTE, 40, amp, false, false, false));
                hasteOn.add(p.getUniqueId());
            } else if (hasteOn.remove(p.getUniqueId())) {
                p.removePotionEffect(org.bukkit.potion.PotionEffectType.HASTE);
            }
        }
    }

    private void updateRings() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean wearing = RING_ID.equals(idOf(p.getInventory().getItemInOffHand()));
            if (wearing) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 60, 0, false, false, false));
                ringActive.add(p.getUniqueId());
            } else if (ringActive.remove(p.getUniqueId())) {
                p.removePotionEffect(PotionEffectType.INVISIBILITY);
            }
        }
    }

    // ---------- Hache exaltée : casse un arbre entier ----------

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (!AXE_ID.equals(idOf(tool))) return;
        Block origin = e.getBlock();
        if (!origin.getType().name().endsWith("_LOG")) return;

        Material wood = origin.getType();
        Deque<Block> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        queue.add(origin);
        seen.add(origin.getLocation().toString());
        int count = 0;

        while (!queue.isEmpty() && count < MAX_TREE_LOGS) {
            Block b = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        Block n = b.getRelative(dx, dy, dz);
                        if (n.getType() != wood) continue;
                        if (!seen.add(n.getLocation().toString())) continue;
                        if (!villes.canBreak(p, n)) continue;
                        queue.add(n);
                    }
                }
            }
            if (b != origin) {
                b.breakNaturally(tool);
                count++;
                damage(p, tool);
            }
        }
    }

    private void damage(Player p, ItemStack tool) {
        if (!(tool.getItemMeta() instanceof Damageable d)) return;
        d.setDamage(d.getDamage() + 1);
        tool.setItemMeta((ItemMeta) d);
        if (d.getDamage() >= tool.getType().getMaxDurability()) {
            p.getInventory().setItemInMainHand(null);
            p.sendMessage(Component.text("Ta hache exaltée est cassée.", NamedTextColor.RED));
        }
    }

    // ---------- /ec, /craft, /ecreset ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase();
        if (name.equals("ecreset")) {
            if (!sender.hasPermission("serverplugin.ecreset")) {
                sender.sendMessage("§cTu n'as pas la permission.");
                return true;
            }
            resetAll();
            sender.sendMessage("§aLes enderchests ont été réinitialisés (sauf Frauptis).");
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Cette commande est réservée aux joueurs.");
            return true;
        }
        if (premium.tierOf(p.getUniqueId()) == null && !p.isOp()) {
            p.sendMessage("§cRéservé aux premium et premium+.");
            return true;
        }
        if (name.equals("ec")) {
            p.openInventory(p.getEnderChest());
        } else if (name.equals("craft")) {
            p.openWorkbench(null, true);
        }
        return true;
    }

    private void resetAll() {
        long now = System.currentTimeMillis();
        data.set("ecreset.time", now);
        save();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().equalsIgnoreCase(KEEP_ENDER)) continue;
            p.getEnderChest().clear();
            data.set("ecreset.done." + p.getUniqueId(), now);
        }
        save();
    }

    /** À la connexion : si un reset a eu lieu depuis la dernière connexion, on vide l'enderchest. */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (p.getName().equalsIgnoreCase(KEEP_ENDER)) return;
        long global = data.getLong("ecreset.time", 0L);
        long done = data.getLong("ecreset.done." + p.getUniqueId(), 0L);
        if (global > done) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                p.getEnderChest().clear();
                data.set("ecreset.done." + p.getUniqueId(), global);
                save();
            }, 20L);
        }
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Impossible de sauvegarder extra.yml : " + ex.getMessage());
        }
    }
}
