package fr.monserveur.plugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Marchand exalté.
 * - Apparition au point d'apparition du monde principal : 1 chance sur 153 750, tirée toutes les 15 minutes.
 * - /spawnmarchant (ops) : le fait apparaître tout de suite s'il n'existe pas.
 * - Il ne bouge pas, il ne peut pas être tué. Clic droit : 5 articles tirés au hasard chaque jour, achat en rubis.
 * - /marchantcompletepasse <pseudo> (ops) : donne tous les articles du marchand.
 * - Enchantement Replanteur : achat, puis appliqué à la houe en netherite tenue en main.
 *   Clic droit sur une culture (blé, carotte, patate, betterave, verrue) avec la houe : récolte et replante un carré 3x3.
 */
public final class MerchantManager implements CommandExecutor, Listener {

    private static final int CHANCE = 153750;
    private static final long INTERVAL_TICKS = 20L * 60 * 15;
    private static final long PRICE = 200;
    private static final String NAME = "Marchand exalté";
    private static final long LIFETIME_TICKS = 20L * 60 * 20;

    private final JavaPlugin plugin;
    private final RubisManager rubis;
    private final ExtraItemsManager extra;
    private final SpecialItemManager special;
    private final VilleManager villes;
    private final ExaltedManager exalted;
    private final NamespacedKey merchantKey;
    private final NamespacedKey replanteurKey;
    private final NamespacedKey replantCropsKey;
    private static final List<Material> CROP_BOOKS = List.of(Material.WHEAT, Material.CARROTS,
            Material.POTATOES, Material.BEETROOTS, Material.NETHER_WART);

    /** Un article du marchand : identifiant, prix en rubis, fabrique de l'objet. */
    private record Offer(String id, String label, long price, java.util.function.Supplier<ItemStack> maker) { }

    private static final class MenuHolder implements InventoryHolder {
        final java.util.Map<Integer, Offer> bySlot = new java.util.HashMap<>();

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private static final List<Material> CROPS = List.of(Material.WHEAT, Material.CARROTS,
            Material.POTATOES, Material.BEETROOTS, Material.NETHER_WART);

    public MerchantManager(JavaPlugin plugin, RubisManager rubis, ExtraItemsManager extra,
                           SpecialItemManager special, VilleManager villes, ExaltedManager exalted) {
        this.plugin = plugin;
        this.rubis = rubis;
        this.extra = extra;
        this.special = special;
        this.villes = villes;
        this.exalted = exalted;
        this.merchantKey = new NamespacedKey(plugin, "marchand_exalte");
        this.replanteurKey = new NamespacedKey(plugin, "replanteur");
        this.replantCropsKey = new NamespacedKey(plugin, "replanteur_houe");
    }

    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            java.time.DayOfWeek dow = java.time.LocalDate.now(java.time.ZoneId.of("Europe/Paris")).getDayOfWeek();
            boolean weekend = dow == java.time.DayOfWeek.SATURDAY || dow == java.time.DayOfWeek.SUNDAY;
            int chance = weekend ? CHANCE / 3 : CHANCE; // week-end : apparition 3 fois plus fréquente
            if (ThreadLocalRandom.current().nextInt(chance) == 0) spawnIfAbsent();
        }, INTERVAL_TICKS, INTERVAL_TICKS);
    }

    // ---------- Apparition ----------

    private World mainWorld() {
        return Bukkit.getWorlds().get(0);
    }

    private boolean exists() {
        World w = mainWorld();
        for (Entity en : w.getEntitiesByClass(Villager.class)) {
            if (en.getPersistentDataContainer().has(merchantKey, PersistentDataType.BYTE)) return true;
        }
        return false;
    }

    /** Fait apparaître le marchand au point d'apparition, s'il n'existe pas déjà. Retourne true si spawné. */
    /** Tête avec le skin du joueur donné (affichée sur le marchant). */
    private static ItemStack skinHead(String playerName) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        org.bukkit.inventory.meta.SkullMeta meta = (org.bukkit.inventory.meta.SkullMeta) head.getItemMeta();
        meta.setOwningPlayer(Bukkit.getOfflinePlayer(playerName));
        head.setItemMeta(meta);
        return head;
    }

    public boolean spawnIfAbsent() {
        if (exists()) return false;
        World w = mainWorld();
        Villager v = w.spawn(w.getSpawnLocation(), Villager.class, vil -> {
            vil.setAI(false);
            vil.setInvulnerable(true);
            vil.setPersistent(true);
            vil.setCustomName(NAME);
            vil.setCustomNameVisible(true);
            vil.getPersistentDataContainer().set(merchantKey, PersistentDataType.BYTE, (byte) 1);
        });
        Bukkit.broadcast(Component.text("Un marchand exalté est apparu au spawn !", NamedTextColor.GOLD, TextDecoration.BOLD));
        if (v != null) {
            plugin.getServer().getScheduler().runTaskLater(plugin, this::despawnAll, LIFETIME_TICKS);
        }
        return v != null;
    }

    /** Supprime tous les marchands exaltés. Retourne leur nombre. */
    public int despawnAll() {
        int count = 0;
        for (Entity en : mainWorld().getEntitiesByClass(Villager.class)) {
            if (isMerchant(en)) {
                en.remove();
                count++;
            }
        }
        if (count > 0) Bukkit.broadcast(Component.text("Le marchand exalté a quitté le spawn.", NamedTextColor.GRAY));
        return count;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("marchantcompletepasse")) {
            if (!sender.hasPermission("serverplugin.spawnmarchant")) {
                sender.sendMessage("§cTu n'as pas la permission.");
                return true;
            }
            if (args.length != 1) {
                sender.sendMessage("§cUsage : /marchantcompletepasse <pseudo>");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                sender.sendMessage("§cJoueur introuvable (il doit être connecté).");
                return true;
            }
            giveAll(target);
            sender.sendMessage("§aTous les articles du marchand donnés à " + target.getName() + ".");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("marchantmenu")) {
            if (sender instanceof Player mp) openMenu(mp);
            else sender.sendMessage("Réservé aux joueurs.");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("marchantdespawn")) {
            if (!sender.hasPermission("serverplugin.spawnmarchant")) {
                sender.sendMessage("§cTu n'as pas la permission.");
                return true;
            }
            sender.sendMessage("§a" + despawnAll() + " marchand(s) supprimé(s).");
            return true;
        }
        if (!sender.hasPermission("serverplugin.spawnmarchant")) {
            sender.sendMessage("§cTu n'as pas la permission.");
            return true;
        }
        sender.sendMessage(spawnIfAbsent() ? "§aMarchand exalté apparu au spawn." : "§cLe marchand existe déjà.");
        return true;
    }

    // ---------- Achat ----------

    private boolean isMerchant(Entity e) {
        return e.getPersistentDataContainer().has(merchantKey, PersistentDataType.BYTE);
    }

    /** Tous les articles que le marchand peut proposer (5 sont tirés au hasard chaque jour). */
    private List<Offer> pool() {
        List<Offer> list = new ArrayList<>();
        list.add(new Offer("bague", "Bague d'invisibilité", 200, extra::createRing));
        list.add(new Offer("hache", "Hache exaltée", 200, extra::createAxe));
        list.add(new Offer("pioche", "Pioche exaltée", 200, special::createPickaxe));
        for (Material crop : CROP_BOOKS) {
            list.add(new Offer("replanteur_" + crop.name(), "Livre Replanteur " + cropLabel(crop), 200,
                    () -> replanteurBook(crop)));
        }
        list.add(new Offer(ExaltedManager.CATALYST_ID, "Catalyseur d'enchantement", 120,
                () -> exalted.create(ExaltedManager.CATALYST_ID)));
        list.add(new Offer(ExaltedManager.KEY_ID, "Clé exaltée", 70,
                () -> exalted.create(ExaltedManager.KEY_ID)));
        for (String armorId : ExaltedManager.ARMOR_IDS) {
            list.add(new Offer(armorId, "Armure exaltée", 400, () -> exalted.create(armorId)));
        }
        return list;
    }

    /** 5 articles tirés au hasard, identiques pour tout le monde pendant une journée (heure de Paris). */
    private List<Offer> todayOffers() {
        List<Offer> all = pool();
        long day = java.time.LocalDate.now(java.time.ZoneId.of("Europe/Paris")).toEpochDay();
        java.util.Collections.shuffle(all, new java.util.Random(day * 31L + 7L));
        return new ArrayList<>(all.subList(0, Math.min(5, all.size())));
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (!isMerchant(e.getRightClicked())) return;
        e.setCancelled(true);
        openMenu(e.getPlayer());
    }

    /** Ouvre le menu du marchant (utilisé par /marchantmenu, à lier à un PNJ via /createpnj). */
    public void openMenu(Player p) {
        MenuHolder holder = new MenuHolder();
        Inventory inv = Bukkit.createInventory(holder, 27,
                Component.text(NAME + " (offres du jour)", NamedTextColor.GOLD, TextDecoration.BOLD));
        int slot = 11;
        for (Offer o : todayOffers()) {
            inv.setItem(slot, priced(o));
            holder.bySlot.put(slot, o);
            slot++;
        }
        Offer keyOffer = new Offer(ExaltedManager.KEY_ID, "Clé des Exaltés", 70, () -> exalted.create(ExaltedManager.KEY_ID));
        inv.setItem(22, priced(keyOffer));
        holder.bySlot.put(22, keyOffer);
        p.openInventory(inv);
    }

    /** Donne un par un tous les articles du marchand à un joueur (staff). */
    private void giveAll(Player target) {
        for (Offer o : pool()) {
            target.getInventory().addItem(o.maker().get());
        }
    }

    private ItemStack replanteurBook(Material crop) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        meta.displayName(Component.text("Livre Replanteur " + cropLabel(crop), NamedTextColor.GREEN, TextDecoration.BOLD));
        meta.lore(List.of(Component.text("Livre d'enchantement Replanteur", NamedTextColor.GREEN),
                Component.text("Dans l'enclume : houe en netherite + livre", NamedTextColor.GRAY),
                Component.text("La houe récolte et replante un carré 3x3", NamedTextColor.GRAY),
                Component.text("Plusieurs cultures possibles sur une même houe", NamedTextColor.GRAY)));
        meta.getPersistentDataContainer().set(replanteurKey, PersistentDataType.STRING, crop.name());
        book.setItemMeta(meta);
        return book;
    }

    static String cropLabel(Material crop) {
        return switch (crop) {
            case WHEAT -> "Blé";
            case CARROTS -> "Carotte";
            case POTATOES -> "Patate";
            case BEETROOTS -> "Betterave";
            case NETHER_WART -> "Verrue du Nether";
            default -> crop.name();
        };
    }

    private ItemStack priced(Offer o) {
        ItemStack item = o.maker().get();
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = new ArrayList<>(meta.hasLore() && meta.lore() != null ? meta.lore() : List.of());
        lore.add(Component.text(o.price() + " rubis", NamedTextColor.RED));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof MenuHolder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        Offer offer = holder.bySlot.get(e.getSlot());
        if (offer == null) return;

        if (!pay(p, offer.price())) return;
        p.getInventory().addItem(offer.maker().get());
        p.sendMessage("§aAchat effectué pour " + offer.price() + " rubis.");
    }

    private boolean pay(Player p, long price) {
        if (rubis.get(p.getUniqueId()) < price) {
            p.sendMessage("§cTu n'as pas assez de rubis (" + price + " requis).");
            return false;
        }
        rubis.set(p.getUniqueId(), rubis.get(p.getUniqueId()) - price);
        rubis.refresh(p);
        return true;
    }

    // ---------- Replanteur (livre, sans houe) ----------

    /** Cultures utilisables avec l'objet en main : livre (une culture) ou houe (plusieurs cultures). */
    private java.util.Set<Material> cropsOf(ItemStack item) {
        java.util.Set<Material> out = new java.util.HashSet<>();
        if (item == null || !item.hasItemMeta()) return out;
        var pdc = item.getItemMeta().getPersistentDataContainer();
        String single = pdc.get(replanteurKey, PersistentDataType.STRING);
        if (single != null) addCrop(out, single);
        String many = pdc.get(replantCropsKey, PersistentDataType.STRING);
        if (many != null) for (String c : many.split(",")) addCrop(out, c);
        return out;
    }

    private static void addCrop(java.util.Set<Material> out, String name) {
        try {
            out.add(Material.valueOf(name));
        } catch (IllegalArgumentException ignored) {
        }
    }

    /** Anvil : houe en netherite + livre replanteur = la houe gagne la culture (nom inchangé). */
    @EventHandler
    public void onAnvilReplanteur(org.bukkit.event.inventory.PrepareAnvilEvent e) {
        ItemStack hoe = e.getInventory().getFirstItem();
        ItemStack book = e.getInventory().getSecondItem();
        if (hoe == null || book == null) return;
        if (hoe.getType() != Material.NETHERITE_HOE) return;
        java.util.Set<Material> bookCrops = cropsOf(book);
        if (bookCrops.isEmpty()) return;
        java.util.Set<Material> hoeCrops = new java.util.HashSet<>(cropsOf(hoe));
        if (hoeCrops.containsAll(bookCrops)) return;
        hoeCrops.addAll(bookCrops);
        ItemStack result = hoe.clone();
        ItemMeta meta = result.getItemMeta();
        List<String> names = new ArrayList<>();
        for (Material m : hoeCrops) names.add(m.name());
        meta.getPersistentDataContainer().set(replantCropsKey, PersistentDataType.STRING, String.join(",", names));
        List<net.kyori.adventure.text.Component> red = new ArrayList<>();
        for (String n : names) red.add(Component.text("Replanteur : " + cropLabel(Material.valueOf(n)), NamedTextColor.RED));
        meta.lore(red);
        result.setItemMeta(meta);
        e.setResult(result);
        e.getInventory().setRepairCost(1);
    }

    @EventHandler
    public void onRightCrop(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Block center = e.getClickedBlock();
        if (center == null) return;
        java.util.Set<Material> crops = cropsOf(p.getInventory().getItemInMainHand());
        if (crops.isEmpty() || !crops.contains(center.getType())) return;
        Material crop = center.getType();
        e.setCancelled(true);

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Block b = center.getRelative(dx, 0, dz);
                if (b.getType() != crop) continue;
                if (!villes.canBreak(p, b)) continue;
                if (!(b.getBlockData() instanceof Ageable age)) continue;
                if (age.getAge() < age.getMaximumAge()) continue;
                for (ItemStack drop : b.getDrops(new ItemStack(Material.NETHERITE_HOE))) {
                    b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), drop);
                }
                age.setAge(0);
                b.setBlockData(age, false);
            }
        }
    }

    @EventHandler
    public void onBreakReplanteur(BlockBreakEvent e) {
        java.util.Set<Material> crops = cropsOf(e.getPlayer().getInventory().getItemInMainHand());
        if (!crops.isEmpty() && crops.contains(e.getBlock().getType())) e.setCancelled(true);
    }
}
